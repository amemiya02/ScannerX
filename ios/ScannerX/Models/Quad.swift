import CoreGraphics

/// 归一化四边形（0...1），原点在图像左上角。用于描述文档在原图中的位置。
struct Quad: Codable, Hashable, Sendable {
    var topLeft: CGPoint
    var topRight: CGPoint
    var bottomRight: CGPoint
    var bottomLeft: CGPoint

    static let full = Quad(
        topLeft: CGPoint(x: 0, y: 0),
        topRight: CGPoint(x: 1, y: 0),
        bottomRight: CGPoint(x: 1, y: 1),
        bottomLeft: CGPoint(x: 0, y: 1)
    )

    /// 顺时针顺序：左上、右上、右下、左下。
    var points: [CGPoint] { [topLeft, topRight, bottomRight, bottomLeft] }

    var isFull: Bool {
        zip(points, Quad.full.points).allSatisfy { abs($0.x - $1.x) < 0.002 && abs($0.y - $1.y) < 0.002 }
    }

    /// 忽略浮点误差的相等判断（旋转往返后坐标会有 1e-16 级的偏差）。
    func isClose(to other: Quad, tolerance: CGFloat = 1e-6) -> Bool {
        zip(points, other.points).allSatisfy { abs($0.x - $1.x) < tolerance && abs($0.y - $1.y) < tolerance }
    }

    /// 鞋带公式求面积（归一化后满幅为 1）。
    var area: CGFloat {
        let p = points
        var sum: CGFloat = 0
        for i in 0..<4 {
            let a = p[i], b = p[(i + 1) % 4]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2
    }

    var isConvex: Bool {
        let p = points
        var sign: CGFloat = 0
        for i in 0..<4 {
            let a = p[i], b = p[(i + 1) % 4], c = p[(i + 2) % 4]
            let cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if abs(cross) < 1e-9 { return false }
            if sign == 0 { sign = cross } else if (cross > 0) != (sign > 0) { return false }
        }
        return true
    }

    func clamped() -> Quad {
        func c(_ p: CGPoint) -> CGPoint { CGPoint(x: min(max(p.x, 0), 1), y: min(max(p.y, 0), 1)) }
        return Quad(topLeft: c(topLeft), topRight: c(topRight), bottomRight: c(bottomRight), bottomLeft: c(bottomLeft))
    }

    /// 图像顺时针旋转 90° 后，同一个四边形在新坐标系中的表示。
    func rotatedClockwise() -> Quad {
        func r(_ p: CGPoint) -> CGPoint { CGPoint(x: 1 - p.y, y: p.x) }
        return Quad(topLeft: r(bottomLeft), topRight: r(topLeft), bottomRight: r(topRight), bottomLeft: r(bottomRight))
    }

    func rotated(quarterTurns: Int) -> Quad {
        let n = ((quarterTurns % 4) + 4) % 4
        return (0..<n).reduce(self) { quad, _ in quad.rotatedClockwise() }
    }
}
