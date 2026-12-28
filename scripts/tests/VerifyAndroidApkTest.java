import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class VerifyAndroidApkTest {
    public static void main(String[] args) throws IOException {
        for (String abi : new String[]{"arm64-v8a", "armeabi-v7a", "x86_64", "x86"}) {
            testArchive(abi, false);
            testArchive(abi, true);
        }
    }

    private static void testArchive(String abi, boolean bundle) throws IOException {
        boolean wide = abi.equals("arm64-v8a") || abi.equals("x86_64");
        Path dir = Files.createTempDirectory("plain-android-elf-test-");
        String extension = bundle ? ".aab" : ".apk";
        Path complete = dir.resolve("complete" + extension);
        Path truncated = dir.resolve("truncated" + extension);
        String entry = (bundle ? "base/" : "") + "lib/" + abi + "/libplain_rust.so";
        int sectionSize = wide ? 128 : 80;
        try {
            byte[] bytes = new byte[128 + sectionSize];
            var header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            header.put(new byte[]{0x7f, 'E', 'L', 'F', (byte) (wide ? 2 : 1), 1});
            if (wide) {
                header.putLong(32, 64).putShort(54, (short) 56).putShort(56, (short) 1);
                header.putLong(40, 128).putShort(58, (short) 64).putShort(60, (short) 2);
                header.putInt(64, 1).putLong(64 + 48, 16384);
            } else {
                header.putInt(28, 52).putShort(42, (short) 32).putShort(44, (short) 1);
                header.putInt(32, 128).putShort(46, (short) 40).putShort(48, (short) 2);
            }
            writeArchive(complete, entry, bytes);
            VerifyAndroidApk.verify(complete, abi);
            writeArchive(truncated, entry, Arrays.copyOf(bytes, bytes.length - 1));
            try {
                VerifyAndroidApk.verify(truncated, abi);
                throw new AssertionError("accepted a truncated section table: " + abi + extension);
            } catch (IOException expected) {
                if (!expected.getMessage().contains("invalid section header offset/size: 128/" + sectionSize)) throw expected;
            }
            if (wide) {
                header.putLong(64 + 48, 4096);
                writeArchive(complete, entry, bytes);
                try {
                    VerifyAndroidApk.main(new String[]{complete.toString(), abi});
                    throw new AssertionError("accepted a 4 KB load segment: " + abi + extension);
                } catch (IOException expected) {
                    if (!expected.getMessage().contains("16 KB")) throw expected;
                }
            }
        } finally {
            Files.deleteIfExists(complete);
            Files.deleteIfExists(truncated);
            Files.deleteIfExists(dir);
        }
    }

    private static void writeArchive(Path path, String entry, byte[] bytes) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write(bytes);
        }
    }
}
