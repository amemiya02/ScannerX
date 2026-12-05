import SwiftUI

/// 手动调整文档边缘：拖动四个角点，拖动时显示放大镜以便精确对齐。
struct CropView: View {
    let page: ScanPage
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    /// 显示坐标系（已按页面旋转摆正）下的四边形。
    @State private var quad: Quad
    @State private var image: UIImage?
    @State private var activeCorner: Int?
    @State private var isDetecting = false
    @State private var isSaving = false
    @State private var detectionFailed = 0

    init(page: ScanPage) {
        self.page = page
        _quad = State(initialValue: (page.quad ?? .full).rotated(quarterTurns: page.quarterTurns))
    }

    var body: some View {
        NavigationStack {
            GeometryReader { proxy in
                if let image {
                    editor(image: image, container: proxy.size)
                } else {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .background(Color.black.ignoresSafeArea())
            .navigationTitle("Adjust edges")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", systemImage: "xmark") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done", systemImage: "checkmark") { save() }
                        .disabled(isSaving || image == nil)
                }
                ToolbarItemGroup(placement: .bottomBar) {
                    Button("Auto-detect", systemImage: "wand.and.stars") { detect() }
                        .disabled(isDetecting)
                    Spacer()
                    Button("Full image", systemImage: "arrow.up.left.and.arrow.down.right") {
                        withAnimation(.snappy) { quad = .full }
                    }
                }
            }
            .sensoryFeedback(.error, trigger: detectionFailed)
        }
        .preferredColorScheme(.dark)
        .task {
            let (url, turns) = (page.sourceURL, page.quarterTurns)
            image = await Task.detached(priority: .userInitiated) {
                guard let base = ImageProcessor.downsampled(at: url, maxPixel: 2400)?.cgImage else { return nil }
                let orientation: UIImage.Orientation = switch ((turns % 4) + 4) % 4 {
                case 1: .right
                case 2: .down
                case 3: .left
                default: .up
                }
                return UIImage(cgImage: base, scale: 1, orientation: orientation)
            }.value
        }
    }

    private func editor(image: UIImage, container: CGSize) -> some View {
        let inset: CGFloat = 28
        let available = CGSize(width: max(container.width - inset * 2, 1), height: max(container.height - inset * 2, 1))
        let scale = min(available.width / image.size.width, available.height / image.size.height)
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let rect = CGRect(x: (container.width - size.width) / 2, y: (container.height - size.height) / 2, width: size.width, height: size.height)
        let points = quad.points.map { CGPoint(x: rect.minX + $0.x * rect.width, y: rect.minY + $0.y * rect.height) }

        return ZStack(alignment: .topLeading) {
            Image(uiImage: image)
                .resizable()
                .frame(width: rect.width, height: rect.height)
                .position(x: rect.midX, y: rect.midY)

            // 选区外压暗
            Path { path in
                path.addRect(CGRect(origin: .zero, size: container))
                path.addLines(points)
                path.closeSubpath()
            }
            .fill(Color.black.opacity(0.5), style: FillStyle(eoFill: true))
            .allowsHitTesting(false)

            Path { path in
                path.addLines(points)
                path.closeSubpath()
            }
            .stroke(.white, style: StrokeStyle(lineWidth: 2, lineJoin: .round))
            .allowsHitTesting(false)

            ForEach(0..<4, id: \.self) { index in
                Circle()
                    .fill(.white)
                    .frame(width: activeCorner == index ? 14 : 22, height: activeCorner == index ? 14 : 22)
                    .overlay { Circle().strokeBorder(.black.opacity(0.12), lineWidth: 1) }
                    .shadow(color: .black.opacity(0.35), radius: 4, y: 1)
                    .frame(width: 52, height: 52)
                    .contentShape(.circle)
                    .position(points[index])
                    .gesture(
                        DragGesture(minimumDistance: 0, coordinateSpace: .named("crop"))
                            .onChanged { value in
                                activeCorner = index
                                move(corner: index, to: CGPoint(
                                    x: (value.location.x - rect.minX) / rect.width,
                                    y: (value.location.y - rect.minY) / rect.height
                                ))
                            }
                            .onEnded { _ in activeCorner = nil }
                    )
                    .accessibilityLabel([String(localized: "Top-left corner"), String(localized: "Top-right corner"), String(localized: "Bottom-right corner"), String(localized: "Bottom-left corner")][index])
            }

            if let activeCorner {
                loupe(image: image, rect: rect, corner: quad.points[activeCorner], at: points[activeCorner], container: container)
            }
        }
        .coordinateSpace(.named("crop"))
        .animation(.snappy(duration: 0.15), value: activeCorner)
    }

    private func loupe(image: UIImage, rect: CGRect, corner: CGPoint, at point: CGPoint, container: CGSize) -> some View {
        let diameter: CGFloat = 116
        let zoom: CGFloat = 2.2
        let width = rect.width * zoom, height = rect.height * zoom
        // 默认浮在手指上方；太靠上时改到下方。
        let y = point.y > diameter + 60 ? point.y - diameter / 2 - 44 : point.y + diameter / 2 + 44
        let x = min(max(point.x, diameter / 2 + 8), container.width - diameter / 2 - 8)
        return Image(uiImage: image)
            .resizable()
            .frame(width: width, height: height)
            .offset(x: (0.5 - corner.x) * width, y: (0.5 - corner.y) * height)
            .frame(width: diameter, height: diameter)
            .background(.black)
            .clipShape(.circle)
            .overlay {
                Circle().strokeBorder(.white, lineWidth: 2)
                Circle().fill(.white).frame(width: 6, height: 6).overlay { Circle().strokeBorder(.black.opacity(0.6), lineWidth: 1) }
            }
            .shadow(color: .black.opacity(0.4), radius: 10, y: 4)
            .position(x: x, y: y)
            .allowsHitTesting(false)
            .transition(.scale(scale: 0.6).combined(with: .opacity))
    }

    private func move(corner index: Int, to point: CGPoint) {
        var candidate = quad
        let clamped = CGPoint(x: min(max(point.x, 0), 1), y: min(max(point.y, 0), 1))
        switch index {
        case 0: candidate.topLeft = clamped
        case 1: candidate.topRight = clamped
        case 2: candidate.bottomRight = clamped
        default: candidate.bottomLeft = clamped
        }
        // 不允许把四边形拖成凹的或自相交的形状。
        if candidate.isConvex, candidate.area > 0.01 {
            quad = candidate
        }
    }

    private func detect() {
        isDetecting = true
        let (url, turns) = (page.sourceURL, page.quarterTurns)
        Task {
            let detected = await DocumentDetector.detect(imageAt: url)
            isDetecting = false
            if let detected {
                withAnimation(.snappy) { quad = detected.rotated(quarterTurns: turns) }
            } else {
                detectionFailed += 1
            }
        }
    }

    private func save() {
        // 没有改动时直接关闭，避免无谓的重新渲染和文字识别结果作废。
        guard !quad.isClose(to: (page.quad ?? .full).rotated(quarterTurns: page.quarterTurns)) else {
            dismiss()
            return
        }
        isSaving = true
        let source = quad.rotated(quarterTurns: 4 - page.quarterTurns)
        Task {
            await library.update(page, quad: .some(source.isFull ? nil : source))
            dismiss()
        }
    }
}
