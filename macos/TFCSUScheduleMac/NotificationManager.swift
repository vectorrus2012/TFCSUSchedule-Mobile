import Foundation
import UserNotifications

struct TrackedScheduleSnapshot {
    let selection: TrackedSelection
    let schedule: ScheduleEnvelope
}

final class NotificationManager: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationManager()

    private let center = UNUserNotificationCenter.current()

    private override init() {
        super.init()
        center.delegate = self
    }

    func requestAuthorization() async -> Bool {
        do {
            return try await center.requestAuthorization(options: [.alert, .sound, .badge])
        } catch {
            return false
        }
    }

    func cancelAll() {
        center.removeAllPendingNotificationRequests()
        center.removeAllDeliveredNotifications()
    }

    func replaceNotifications(from snapshots: [TrackedScheduleSnapshot]) async -> Int {
        center.removeAllPendingNotificationRequests()

        var events: [String: LessonNotificationEvent] = [:]
        let now = Date()

        for snapshot in snapshots {
            let reason = trackingReason(snapshot.selection)
            let leadMinutes = snapshot.selection.leadMinutes
            for day in snapshot.schedule.days {
                for lesson in day.lessons {
                    guard let lessonStart = lessonStart(date: day.date, time: lesson.time) else {
                        continue
                    }
                    let fireDate = lessonStart.addingTimeInterval(TimeInterval(-leadMinutes * 60))
                    guard fireDate.timeIntervalSince(now) > 1 else { continue }

                    let key = [day.date, startPart(lesson.time), lesson.discipline,
                               lesson.auditorium ?? "", String(leadMinutes)]
                        .joined(separator: "|")
                    if var event = events[key] {
                        event.reasons.insert(reason)
                        events[key] = event
                    } else {
                        events[key] = LessonNotificationEvent(
                            fireDate: fireDate,
                            lessonStart: lessonStart,
                            lesson: lesson,
                            leadMinutes: leadMinutes,
                            reasons: [reason]
                        )
                    }
                }
            }
        }

        let upcoming = events.values.sorted { $0.fireDate < $1.fireDate }.prefix(60)
        var scheduled = 0
        for (index, event) in upcoming.enumerated() {
            let content = UNMutableNotificationContent()
            content.title = event.leadMinutes == 0
                ? "Пара начинается"
                : "Пара через \(event.leadMinutes) мин."
            content.body = notificationBody(event)
            content.sound = .default
            content.userInfo = ["lessonStart": event.lessonStart.timeIntervalSince1970]

            let interval = max(1, event.fireDate.timeIntervalSinceNow)
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
            let identifier = "tfcsu.lesson.\(Int(event.lessonStart.timeIntervalSince1970)).\(index)"
            do {
                try await center.add(UNNotificationRequest(
                    identifier: identifier,
                    content: content,
                    trigger: trigger
                ))
                scheduled += 1
            } catch {
                continue
            }
        }
        return scheduled
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                willPresent notification: UNNotification) async
        -> UNNotificationPresentationOptions {
        [.banner, .sound]
    }

    private func notificationBody(_ event: LessonNotificationEvent) -> String {
        var details = [event.lesson.discipline]
        if !event.lesson.time.isEmpty { details.append(event.lesson.time) }
        if let room = event.lesson.auditorium, !room.isEmpty {
            details.append("ауд. \(room)")
        }
        let reasons = event.reasons.sorted().joined(separator: ", ")
        return details.joined(separator: " · ") + "\nОтслеживание: " + reasons
    }

    private func trackingReason(_ selection: TrackedSelection) -> String {
        switch selection.kind {
        case .group: "группа \(selection.item.title)"
        case .teacher: "преподаватель \(selection.item.title)"
        case .auditorium: selection.item.title.lowercased()
        }
    }

    private func lessonStart(date: String, time: String) -> Date? {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "Asia/Yekaterinburg")
        formatter.dateFormat = "yyyy-MM-dd H:mm"
        return formatter.date(from: "\(date) \(startPart(time))")
    }

    private func startPart(_ time: String) -> String {
        let value = time.trimmingCharacters(in: .whitespacesAndNewlines)
        let separators = CharacterSet(charactersIn: "-–—")
        return value.components(separatedBy: separators).first?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? value
    }
}

private struct LessonNotificationEvent {
    let fireDate: Date
    let lessonStart: Date
    let lesson: Lesson
    let leadMinutes: Int
    var reasons: Set<String>
}
