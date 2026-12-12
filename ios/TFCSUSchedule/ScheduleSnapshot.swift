import Foundation
import ImageIO
import SwiftUI
import UniformTypeIdentifiers

#if os(iOS)
import UIKit
#endif

struct SnapshotFile: Identifiable {
    let url: URL
    var id: URL { url }
}

@MainActor
enum ScheduleSnapshotExporter {
    static func makeFile(title: String, subtitle: String, period: String,
                         days: [ScheduleDay], kind: ScheduleKind) -> SnapshotFile? {
        guard !days.isEmpty else { return nil }
        let content = ScheduleSnapshotView(
            title: title,
            subtitle: subtitle,
            period: period,
            days: days,
            kind: kind
        )
        .environment(\.colorScheme, .light)

        let renderer = ImageRenderer(content: content)
        renderer.scale = 1.5
        renderer.proposedSize = ProposedViewSize(width: 720, height: nil)
        guard let image = renderer.cgImage else { return nil }

        let folder = FileManager.default.temporaryDirectory
            .appendingPathComponent("TFCSUScheduleSnapshots", isDirectory: true)
        do {
            try FileManager.default.createDirectory(at: folder,
                                                    withIntermediateDirectories: true)
            let stamp = ISO8601DateFormatter().string(from: Date())
                .replacingOccurrences(of: ":", with: "-")
            let url = folder.appendingPathComponent("Расписание_\(stamp).png")
            guard let destination = CGImageDestinationCreateWithURL(
                url as CFURL,
                UTType.png.identifier as CFString,
                1,
                nil
            ) else { return nil }
            CGImageDestinationAddImage(destination, image, nil)
            guard CGImageDestinationFinalize(destination) else { return nil }
            return SnapshotFile(url: url)
        } catch {
            return nil
        }
    }
}

private struct ScheduleSnapshotView: View {
    let title: String
    let subtitle: String
    let period: String
    let days: [ScheduleDay]
    let kind: ScheduleKind

    var body: some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 7) {
                Text("Расписание ТФ ЧелГУ")
                    .font(.system(size: 28, weight: .bold))
                Text(title)
                    .font(.system(size: 22, weight: .semibold))
                if !subtitle.isEmpty {
                    Text(subtitle)
                        .font(.system(size: 16))
                        .foregroundStyle(.white.opacity(0.82))
                }
                Text(period)
                    .font(.system(size: 16, weight: .medium))
                    .foregroundStyle(.white.opacity(0.9))
            }
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(26)
            .background(Color.brandHeader)

            VStack(spacing: 18) {
                ForEach(days) { day in
                    SnapshotDayCard(day: day, kind: kind)
                }
            }
            .padding(24)
        }
        .frame(width: 720)
        .fixedSize(horizontal: false, vertical: true)
        .background(Color(red: 243 / 255, green: 246 / 255, blue: 248 / 255))
    }
}

private struct SnapshotDayCard: View {
    let day: ScheduleDay
    let kind: ScheduleKind

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("\(day.weekday), \(formattedDate)")
                    .font(.system(size: 19, weight: .bold))
                    .foregroundStyle(Color.brandHeader)
                Spacer()
                Text("Неделя \(day.weekNumber)")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(Color.gray)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 14)

            Divider()

            if day.lessons.isEmpty {
                Text("Занятий нет")
                    .font(.system(size: 16))
                    .foregroundStyle(Color.gray)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(18)
            } else {
                ForEach(Array(day.lessons.enumerated()), id: \.offset) { index, lesson in
                    SnapshotLessonRow(lesson: lesson, kind: kind)
                    if index < day.lessons.count - 1 {
                        Divider().padding(.leading, 82)
                    }
                }
            }
        }
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14)
                .stroke(Color.black.opacity(0.1), lineWidth: 1)
        }
    }

    private var formattedDate: String {
        let source = DateFormatter()
        source.locale = Locale(identifier: "en_US_POSIX")
        source.dateFormat = "yyyy-MM-dd"
        guard let date = source.date(from: day.date) else { return day.date }
        let result = DateFormatter()
        result.locale = Locale(identifier: "ru_RU")
        result.dateFormat = "d MMMM"
        return result.string(from: date)
    }
}

private struct SnapshotLessonRow: View {
    let lesson: Lesson
    let kind: ScheduleKind

    var body: some View {
        HStack(alignment: .top, spacing: 15) {
            Text(lesson.number.isEmpty ? "—" : lesson.number)
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 48, height: 48)
                .background(Color.brandHeader, in: RoundedRectangle(cornerRadius: 11))

            VStack(alignment: .leading, spacing: 5) {
                Text(lesson.discipline)
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(Color(red: 26 / 255, green: 34 / 255, blue: 39 / 255))
                Text([lesson.time, lesson.format].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.system(size: 15))
                    .foregroundStyle(Color.gray)
                if let peopleLine, !peopleLine.isEmpty {
                    Text(peopleLine)
                        .font(.system(size: 15))
                        .foregroundStyle(Color(red: 50 / 255, green: 65 / 255, blue: 74 / 255))
                }
                if kind != .auditorium, let room = lesson.auditorium, !room.isEmpty {
                    Text("Аудитория \(room)")
                        .font(.system(size: 14))
                        .foregroundStyle(Color(red: 50 / 255, green: 65 / 255, blue: 74 / 255))
                }
                if lesson.isSpecial {
                    Text("★ По специальному объявлению")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(Color.orange)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 13)
    }

    private var peopleLine: String? {
        let groups = lesson.groups?.filter { !$0.isEmpty }.joined(separator: ", ") ?? ""
        switch kind {
        case .group:
            return [lesson.teacher ?? "", lesson.teacherTitle ?? ""]
                .filter { !$0.isEmpty }.joined(separator: ", ").nilIfEmpty
        case .teacher:
            return groups.isEmpty ? nil : "Группы: \(groups)"
        case .auditorium:
            return [lesson.teacher ?? "", groups.isEmpty ? "" : "группы: \(groups)"]
                .filter { !$0.isEmpty }.joined(separator: " · ").nilIfEmpty
        }
    }
}

#if os(iOS)
struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
#endif
