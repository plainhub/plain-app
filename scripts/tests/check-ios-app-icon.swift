import CoreGraphics
import Foundation
import ImageIO

func check(_ condition: Bool, _ message: String) {
    guard condition else {
        FileHandle.standardError.write(Data("\(message)\n".utf8))
        exit(1)
    }
}

guard CommandLine.arguments.count == 2 else {
    fatalError("Pass the 60 pt @3x icon PNG rendered by devicectl device info appIcon")
}
let path = CommandLine.arguments[1]
guard let source = CGImageSourceCreateWithURL(URL(fileURLWithPath: path) as CFURL, nil),
      let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
    fatalError("Cannot read the iOS app icon: \(path)")
}
check(image.width == 180 && image.height == 180, "Expected a 60 pt @3x iPhone icon")
let width = image.width
let height = image.height
var pixels = [UInt8](repeating: 0, count: width * height * 4)
pixels.withUnsafeMutableBytes { bytes in
    let context = CGContext(
        data: bytes.baseAddress, width: width, height: height,
        bitsPerComponent: 8, bytesPerRow: width * 4,
        space: CGColorSpace(name: CGColorSpace.sRGB)!,
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    )!
    context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
}
func pixel(_ x: Int, _ y: Int) -> [UInt8] {
    let index = (y * width + x) * 4
    return Array(pixels[index..<(index + 4)])
}
for y in 76...82 {
    for x in 85...91 {
        let hole = pixel(x, y)
        check(hole[3] == 255 && hole.prefix(3).allSatisfy { $0 >= 225 },
              "iOS filled the round cutout in the P instead of showing the white background")
    }
}
let stem = pixel(58, 96)
check(stem[3] == 255 && stem[2] > stem[0] && stem[0] < 145,
      "The cutout must contrast with the indigo P")
let edge = (40...57).map { pixel($0, 95)[0] }
check(edge.first! >= 245 && edge.last! <= 105, "The P stem must contrast with the background")
check(edge.filter { (106...244).contains($0) }.count <= 2,
      "iOS softened the straight edge of the P")
print("iPhone icon: visible cutout and sharp indigo edge verified at 60 pt @3x")
