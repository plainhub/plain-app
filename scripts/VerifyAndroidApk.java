import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class VerifyAndroidApk {
    public static void main(String[] args) throws IOException {
        if (args.length == 0 || args.length > 2) throw new IllegalArgumentException("Usage: VerifyAndroidApk <APK, APK directory or AAB> [ABI]");
        String abi = args.length == 2 ? args[1] : "arm64-v8a";
        Path input = Path.of(args[0]);
        if (!Files.isDirectory(input)) {
            verify(input, abi);
            return;
        }
        List<Path> apks;
        try (var files = Files.walk(input)) {
            apks = files.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".apk")).sorted().toList();
        }
        if (apks.isEmpty()) throw new IOException("No APK in " + input);
        for (Path apk : apks) verify(apk, abi);
    }

    static void verify(Path apk, String abi) throws IOException {
        boolean wide = switch (abi) {
            case "arm64-v8a", "x86_64" -> true;
            case "armeabi-v7a", "x86" -> false;
            default -> throw new IllegalArgumentException("Unsupported Android ABI: " + abi);
        };
        String prefix = apk.toString().endsWith(".aab") ? "base/" : "";
        String library = prefix + "lib/" + abi + "/libplain_rust.so";
        String artifact = apk + ": " + library;
        int width = wide ? 8 : 4;
        int headerSize = wide ? 64 : 52;
        try (var zip = new ZipFile(apk.toFile())) {
            ZipEntry entry = zip.getEntry(library);
            if (entry == null) throw new IOException("Missing library in " + artifact);
            try (var input = zip.getInputStream(entry)) {
                byte[] header = input.readNBytes(headerSize);
                if (header.length != headerSize || header[0] != 0x7f || header[1] != 'E'
                        || header[2] != 'L' || header[3] != 'F' || header[4] != (wide ? 2 : 1) || header[5] != 1) {
                    throw new IOException(artifact + ": invalid ELF header");
                }
                var elf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
                int sizeOffset = wide ? 54 : 42;
                long programOffset = readOffset(elf, wide ? 32 : 28, wide);
                checkTable(artifact, entry.getSize(), "program header", programOffset,
                        elf, sizeOffset, wide ? 56 : 32, headerSize, width);
                checkTable(artifact, entry.getSize(), "section header", readOffset(elf, wide ? 40 : 32, wide),
                        elf, sizeOffset + 4, wide ? 64 : 40, headerSize, width);
                if (wide) {
                    input.skipNBytes(programOffset - headerSize);
                    int count = Short.toUnsignedInt(elf.getShort(sizeOffset + 2));
                    var segment = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN);
                    for (int i = 0; i < count; i++) {
                        if (input.readNBytes(segment.array(), 0, 56) != 56) throw new IOException(artifact + ": truncated program header");
                        if (segment.getInt(0) != 1) continue; // PT_LOAD
                        long alignment = segment.getLong(48);
                        if (alignment < 16384 || Long.bitCount(alignment) != 1
                                || (segment.getLong(8) - segment.getLong(16)) % 16384 != 0) {
                            throw new IOException(artifact + ": load segment " + i + " is not 16 KB aligned");
                        }
                    }
                }
            }
        }
    }

    private static long readOffset(ByteBuffer elf, int index, boolean wide) {
        return wide ? elf.getLong(index) : Integer.toUnsignedLong(elf.getInt(index));
    }

    private static void checkTable(String artifact, long fileSize, String name, long offset, ByteBuffer elf,
                                   int sizeIndex, int expectedStride, int headerSize, int width) throws IOException {
        int stride = Short.toUnsignedInt(elf.getShort(sizeIndex));
        int count = Short.toUnsignedInt(elf.getShort(sizeIndex + 2));
        long size = (long) stride * count;
        if (offset < headerSize || offset % width != 0 || stride != expectedStride || count == 0 || offset > fileSize - size) {
            throw new IOException(artifact + " invalid " + name + " offset/size: "
                    + offset + "/" + size + " (entry length: " + fileSize + ")");
        }
    }
}
