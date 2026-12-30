import CoreGraphics
import Foundation

extension SSTVImage {
    /// The pixels, 0xAARRGGBB in the byte order of the device, as an sRGB image, to show or to store.
    public var cgImage: CGImage? {
        let provider = CGDataProvider(data: pixels.withUnsafeBytes { Data($0) } as CFData)
        let space = CGColorSpace(name: CGColorSpace.sRGB)
        guard let provider, let space else { return nil }
        return CGImage(
            width: width,
            height: height,
            bitsPerComponent: 8,
            bitsPerPixel: 32,
            bytesPerRow: 4 * width,
            space: space,
            bitmapInfo: CGBitmapInfo(
                rawValue: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
            ),
            provider: provider,
            decode: nil,
            shouldInterpolate: false,
            intent: .defaultIntent
        )
    }
}
