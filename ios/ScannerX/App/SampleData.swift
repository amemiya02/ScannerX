#if DEBUG
import SwiftData
import UIKit

/// 仅用于调试与截图：以 `-seedSamples` 启动参数运行时清空文档库并生成几份示例文档。
@MainActor
enum SampleData {
    private struct Sample {
        var title: String
        var pages: [(heading: String, body: [String])]
        var filter: PageFilter
    }

    /// 示例内容跟随应用语言，保证截图里界面与文档语言一致。
    private static var samples: [Sample] {
        Bundle.main.preferredLocalizations.first?.hasPrefix("zh") == true ? chineseSamples : englishSamples
    }

    private static let englishSamples: [Sample] = [
        Sample(title: "Lease agreement", pages: [
            ("Residential Lease", ["This agreement is made between the Landlord", "and the Tenant for the premises described below.", "1. Term. The lease begins on 1 January 2026", "and ends on 31 December 2026, twelve months in all.", "2. Rent. The monthly rent is $2,450, payable", "on or before the fifth day of each month."]),
            ("3. Security deposit", ["The Tenant pays a deposit of $4,900 on signing.", "If the lease ends without default, the Landlord", "returns the deposit within seven days.", "4. Repairs. The Landlord is responsible for repairs,", "except damage caused by the Tenant's misuse."]),
            ("5. Early termination", ["Either party may end this lease early", "by giving thirty days' written notice", "and paying a fee equal to one month's rent.", "This agreement is signed in two copies,", "one for each party, effective on signature."]),
        ], filter: .original),
        Sample(title: "Q4 Invoice 2026-1187", pages: [
            ("INVOICE", ["Invoice No. 2026-1187", "Date: 28 November 2026", "Design retainer — October      4,200.00", "Prototype workshop (2 days)    3,600.00", "Usability testing sessions     1,850.00", "Subtotal                       9,650.00", "VAT 6%                           579.00", "Total due                     10,229.00"]),
        ], filter: .original),
        Sample(title: "Meeting notes · Product weekly", pages: [
            ("Product Weekly Notes", ["When: 3 December, 2:00 PM", "1. Edge detection accuracy is up to 98%", "2. PDF export now adds a searchable text layer", "3. Toolbox gains page organizer and watermark", "4. Next week: iPad layout and accessibility pass"]),
            ("Action items", ["· Add before/after samples for compression", "· Prepare store screenshots and copy", "· Finish the privacy manifest review", "· Regression test: encrypt and decrypt"]),
        ], filter: .original),
        Sample(title: "Health checkup", pages: [
            ("Health Checkup Report", ["Name: Sample User    Date: 2026-11-12", "Height 172 cm    Weight 66 kg    BMI 22.3", "Blood pressure 118 / 76 mmHg    Pulse 64 bpm", "Fasting glucose 5.1 mmol/L    Cholesterol 4.6 mmol/L", "Summary: all results are within the normal range."]),
        ], filter: .original),
    ]

    private static let chineseSamples: [Sample] = [
        Sample(title: "租房合同", pages: [
            ("房屋租赁合同", ["甲方（出租方）与乙方（承租方）经友好协商，", "就房屋租赁事宜达成如下协议：", "第一条 租赁期限自 2026 年 1 月 1 日起，", "至 2026 年 12 月 31 日止，共计十二个月。", "第二条 租金为每月人民币 6,800 元整，", "乙方应于每月五日前支付当月租金。"]),
            ("第三条 押金", ["乙方于签约当日向甲方支付押金 13,600 元。", "租赁期满且无违约情形，甲方应于七日内", "将押金无息退还乙方。", "第四条 房屋的维修责任由甲方承担，", "因乙方使用不当造成的损坏除外。"]),
            ("第五条 违约责任", ["任何一方提前解除合同，", "应提前三十日书面通知对方，", "并支付相当于一个月租金的违约金。", "本合同一式两份，双方各执一份，", "自双方签字之日起生效。"]),
        ], filter: .original),
        Sample(title: "Q4 Invoice 2026-1187", pages: [
            ("INVOICE", ["Invoice No. 2026-1187", "Date: 28 November 2026", "Design retainer — October      4,200.00", "Prototype workshop (2 days)    3,600.00", "Usability testing sessions     1,850.00", "Subtotal                       9,650.00", "VAT 6%                           579.00", "Total due                     10,229.00"]),
        ], filter: .original),
        Sample(title: "会议纪要 · 产品周会", pages: [
            ("产品周会纪要", ["时间：12 月 3 日 14:00", "一、扫描流程的边缘检测准确率提升到 98%", "二、导出 PDF 默认开启可搜索文字层", "三、工具箱新增页面整理与水印", "四、下周完成 iPad 适配与无障碍走查"]),
            ("待办事项", ["· 补充压缩质量的对比样张", "· 整理应用商店截图与文案", "· 完成隐私清单自查", "· 回归测试：加密与解密"]),
        ], filter: .original),
        Sample(title: "体检报告", pages: [
            ("健康体检报告", ["姓名：示例用户    体检日期：2026-11-12", "身高 172 cm    体重 66 kg    BMI 22.3", "血压 118 / 76 mmHg    心率 64 次/分", "空腹血糖 5.1 mmol/L    总胆固醇 4.6 mmol/L", "结论：各项指标均在正常范围内。"]),
        ], filter: .original),
    ]

    static func seed(into library: Library) {
        // 每次都从同一份示例重新开始，保证截图与界面测试的初始状态一致（也跟随当前语言）。
        for document in (try? library.context.fetch(FetchDescriptor<ScanDocument>())) ?? [] {
            library.delete(document)
        }
        for (offset, sample) in samples.enumerated() {
            let document = library.makeDocument(title: sample.title)
            document.updatedAt = Date.now.addingTimeInterval(-Double(offset) * 5400 - 600)
            document.createdAt = document.updatedAt
            try? PageStore.prepare(document: document.id)
            for (index, content) in sample.pages.enumerated() {
                let page = ScanPage(id: UUID(), documentID: document.id, order: index, filter: sample.filter, quad: nil)
                guard let data = render(heading: content.heading, body: content.body, pageNumber: index + 1).jpegData(compressionQuality: 0.9) else { continue }
                try? data.write(to: page.sourceURL)
                try? data.write(to: page.renderedURL)
                page.text = ([content.heading] + content.body).joined(separator: "\n")
                page.document = document
                library.context.insert(page)
            }
        }
        try? library.context.save()
    }

    /// 截图与界面检查用：`-screen document|page|toolbox|settings|update|tool-<名称>` 直接打开指定界面。
    static func applyDebugScreen(to router: AppRouter, library: Library, updates: UpdateChecker) {
        guard let index = CommandLine.arguments.firstIndex(of: "-screen"), CommandLine.arguments.indices.contains(index + 1) else { return }
        let screen = CommandLine.arguments[index + 1]
        var descriptor = FetchDescriptor<ScanDocument>(sortBy: [SortDescriptor(\.updatedAt, order: .reverse)])
        descriptor.fetchLimit = 1
        let document = try? library.context.fetch(descriptor).first
        switch screen {
        case "document":
            if let document { router.libraryPath = [.document(document)] }
        case "page":
            if let document, let page = document.orderedPages.first { router.libraryPath = [.document(document), .page(page)] }
        case "toolbox":
            router.tab = .toolbox
        case "settings":
            router.showsSettings = true
        case "update":
            updates.offered = AppRelease(
                version: "0.2.0",
                notes: "- Faster edge detection\n- New page organizer\n- Fixes for password-protected PDFs",
                url: URL(string: "https://github.com/amemiya02/ScannerX/releases")!
            )
        default:
            if screen.hasPrefix("tool-"), let tool = PDFTool(rawValue: String(screen.dropFirst(5))) {
                router.tab = .toolbox
                router.toolboxPath = [tool]
            }
        }
    }

    private static func render(heading: String, body: [String], pageNumber: Int) -> UIImage {
        let size = CGSize(width: 1240, height: 1754)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: size, format: format).image { context in
            UIColor(red: 0.995, green: 0.992, blue: 0.985, alpha: 1).setFill()
            context.fill(CGRect(origin: .zero, size: size))
            let ink = UIColor(white: 0.13, alpha: 1)
            (heading as NSString).draw(at: CGPoint(x: 120, y: 150), withAttributes: [
                .font: UIFont.systemFont(ofSize: 64, weight: .bold), .foregroundColor: ink,
            ])
            UIColor(white: 0.13, alpha: 0.85).setFill()
            context.fill(CGRect(x: 120, y: 256, width: 1000, height: 3))
            for (index, line) in body.enumerated() {
                (line as NSString).draw(at: CGPoint(x: 120, y: 320 + CGFloat(index) * 86), withAttributes: [
                    .font: UIFont.systemFont(ofSize: 40, weight: .regular), .foregroundColor: ink,
                ])
            }
            ("— \(pageNumber) —" as NSString).draw(at: CGPoint(x: 570, y: 1640), withAttributes: [
                .font: UIFont.systemFont(ofSize: 28), .foregroundColor: UIColor(white: 0.5, alpha: 1),
            ])
        }
    }
}
#endif
