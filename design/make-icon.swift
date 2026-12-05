import AppKit
let s: CGFloat = 1024
let cs = CGColorSpace(name: CGColorSpace.sRGB)!
let ctx = CGContext(data: nil, width: Int(s), height: Int(s), bitsPerComponent: 8, bytesPerRow: 0, space: cs, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
let colors = [CGColor(srgbRed: 0.36, green: 0.45, blue: 1.0, alpha: 1), CGColor(srgbRed: 0.16, green: 0.20, blue: 0.72, alpha: 1)] as CFArray
let g = CGGradient(colorsSpace: cs, colors: colors, locations: [0, 1])!
ctx.drawLinearGradient(g, start: CGPoint(x: 0, y: s), end: CGPoint(x: s, y: 0), options: [])
// paper
let paper = CGRect(x: 312, y: 232, width: 400, height: 560)
ctx.setShadow(offset: CGSize(width: 0, height: -18), blur: 50, color: CGColor(srgbRed: 0.05, green: 0.07, blue: 0.35, alpha: 0.45))
ctx.setFillColor(CGColor(srgbRed: 1, green: 1, blue: 1, alpha: 1))
ctx.addPath(CGPath(roundedRect: paper, cornerWidth: 36, cornerHeight: 36, transform: nil)); ctx.fillPath()
ctx.setShadow(offset: .zero, blur: 0, color: nil)
// text lines
ctx.setFillColor(CGColor(srgbRed: 0.80, green: 0.83, blue: 0.95, alpha: 1))
for (i, w) in [250.0, 280, 280, 190].enumerated() {
    let r = CGRect(x: 372, y: 690 - CGFloat(i) * 78, width: w, height: 30)
    ctx.addPath(CGPath(roundedRect: r, cornerWidth: 15, cornerHeight: 15, transform: nil)); ctx.fillPath()
}
// scan line
ctx.setFillColor(CGColor(srgbRed: 0.30, green: 0.40, blue: 1.0, alpha: 1))
ctx.addPath(CGPath(roundedRect: CGRect(x: 262, y: 356, width: 500, height: 22), cornerWidth: 11, cornerHeight: 11, transform: nil)); ctx.fillPath()
// corner brackets
ctx.setStrokeColor(CGColor(srgbRed: 1, green: 1, blue: 1, alpha: 0.95)); ctx.setLineWidth(34); ctx.setLineCap(.round); ctx.setLineJoin(.round)
let f = CGRect(x: 196, y: 150, width: 632, height: 724), L: CGFloat = 120
for (cx, cy, dx, dy) in [(f.minX, f.minY, 1.0, 1.0), (f.maxX, f.minY, -1, 1), (f.minX, f.maxY, 1, -1), (f.maxX, f.maxY, -1, -1)] {
    ctx.move(to: CGPoint(x: cx + dx * L, y: cy)); ctx.addLine(to: CGPoint(x: cx, y: cy)); ctx.addLine(to: CGPoint(x: cx, y: cy + dy * L)); ctx.strokePath()
}
let rep = NSBitmapImageRep(cgImage: ctx.makeImage()!)
try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: CommandLine.arguments[1]))
