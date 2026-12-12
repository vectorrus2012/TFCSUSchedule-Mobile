import Foundation

enum ScheduleKind: String, CaseIterable, Codable, Identifiable {
    case group
    case teacher
    case auditorium

    var id: String { rawValue }

    var label: String {
        switch self {
        case .group: "Группа"
        case .teacher: "Преподаватель"
        case .auditorium: "Аудитория"
        }
    }

    var listPath: String {
        switch self {
        case .group: "api/groups/"
        case .teacher: "api/teachers/"
        case .auditorium: "api/auditoriums/"
        }
    }

    var schedulePath: String {
        switch self {
        case .group: "api/schedule/"
        case .teacher: "api/teacher_schedule/"
        case .auditorium: "api/auditorium_schedule/"
        }
    }

    var identifierParameter: String {
        switch self {
        case .group: "group_id"
        case .teacher: "teacher_id"
        case .auditorium: "auditorium_id"
        }
    }
}

struct SelectionItem: Identifiable, Hashable, Codable {
    let id: Int
    let title: String
    let subtitle: String
}

struct TrackedSelection: Identifiable, Hashable, Codable {
    let kind: ScheduleKind
    let item: SelectionItem
    let leadMinutes: Int

    var id: String { "\(kind.rawValue).\(item.id)" }

    init(kind: ScheduleKind, item: SelectionItem, leadMinutes: Int = 10) {
        self.kind = kind
        self.item = item
        self.leadMinutes = leadMinutes
    }

    private enum CodingKeys: String, CodingKey {
        case kind, item, leadMinutes
    }

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        kind = try values.decode(ScheduleKind.self, forKey: .kind)
        item = try values.decode(SelectionItem.self, forKey: .item)
        leadMinutes = try values.decodeIfPresent(Int.self, forKey: .leadMinutes) ?? 10
    }
}

struct GroupListEnvelope: Codable {
    let groups: [GroupDTO]
}

struct GroupDTO: Codable {
    let id: Int
    let title: String
    let formOfEducationLabel: String
    let course: Int
    let faculty: String?
    let updatedAt: String?

    enum CodingKeys: String, CodingKey {
        case id, title, course, faculty
        case formOfEducationLabel = "form_of_education_label"
        case updatedAt = "updated_at"
    }

    var selection: SelectionItem {
        let parts = [formOfEducationLabel, "\(course) курс", faculty ?? ""]
            .filter { !$0.isEmpty }
        return SelectionItem(id: id, title: title, subtitle: parts.joined(separator: " · "))
    }
}

struct TeacherListEnvelope: Codable {
    let teachers: [TeacherDTO]
}

struct TeacherDTO: Codable {
    let id: Int
    let name: String
    let title: String

    var selection: SelectionItem {
        SelectionItem(id: id, title: name, subtitle: title)
    }
}

struct AuditoriumListEnvelope: Codable {
    let auditoriums: [AuditoriumDTO]
}

struct AuditoriumDTO: Codable {
    let id: Int
    let building: Int
    let number: Int

    var selection: SelectionItem {
        let title = number > 0 ? "Аудитория \(number)" : "Аудитория не указана"
        let subtitle = building > 0 ? "Корпус \(building)" : "Корпус не указан"
        return SelectionItem(id: id, title: title, subtitle: subtitle)
    }
}

struct ScheduleEnvelope: Codable {
    let dateFrom: String
    let dateTo: String
    let updatedAt: String?
    let rulesMode: String?
    let days: [ScheduleDay]

    enum CodingKeys: String, CodingKey {
        case days
        case dateFrom = "date_from"
        case dateTo = "date_to"
        case updatedAt = "updated_at"
        case rulesMode = "rules_mode"
    }
}

struct ScheduleDay: Codable, Identifiable, Hashable {
    let date: String
    let weekday: String
    let weekNumber: Int
    let lessons: [Lesson]

    var id: String { date }

    enum CodingKeys: String, CodingKey {
        case date, weekday, lessons
        case weekNumber = "week_number"
    }
}

struct Lesson: Codable, Hashable, Identifiable {
    let number: String
    let time: String
    let discipline: String
    let format: String
    let teacher: String?
    let teacherTitle: String?
    let auditorium: String?
    let isSpecial: Bool
    let groups: [String]?

    var id: String {
        [number, time, discipline, auditorium ?? "", groups?.joined() ?? ""]
            .joined(separator: "|")
    }

    enum CodingKeys: String, CodingKey {
        case number, time, discipline, format, teacher, auditorium, groups
        case teacherTitle = "teacher_title"
        case isSpecial = "is_special"
    }

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        number = try values.decodeIfPresent(String.self, forKey: .number) ?? ""
        time = try values.decodeIfPresent(String.self, forKey: .time) ?? ""
        discipline = try values.decodeIfPresent(String.self, forKey: .discipline) ?? ""
        format = try values.decodeIfPresent(String.self, forKey: .format) ?? ""
        teacher = try values.decodeIfPresent(String.self, forKey: .teacher)
        teacherTitle = try values.decodeIfPresent(String.self, forKey: .teacherTitle)
        isSpecial = try values.decodeIfPresent(Bool.self, forKey: .isSpecial) ?? false
        groups = try values.decodeIfPresent([String].self, forKey: .groups)
        if let text = try? values.decode(String.self, forKey: .auditorium) {
            auditorium = text
        } else if let integer = try? values.decode(Int.self, forKey: .auditorium) {
            auditorium = String(integer)
        } else if let decimal = try? values.decode(Double.self, forKey: .auditorium) {
            auditorium = String(format: "%g", decimal)
        } else {
            auditorium = nil
        }
    }

    init(number: String, time: String, discipline: String, format: String,
         teacher: String?, teacherTitle: String?, auditorium: String?,
         isSpecial: Bool, groups: [String]?) {
        self.number = number
        self.time = time
        self.discipline = discipline
        self.format = format
        self.teacher = teacher
        self.teacherTitle = teacherTitle
        self.auditorium = auditorium
        self.isSpecial = isSpecial
        self.groups = groups
    }
}

struct APIErrorEnvelope: Codable {
    let error: String
}

enum ScheduleError: LocalizedError {
    case invalidResponse
    case server(String)
    case emptyList

    var errorDescription: String? {
        switch self {
        case .invalidResponse: "Некорректный ответ сервера"
        case .server(let message): message
        case .emptyList: "Сервер вернул пустой список"
        }
    }
}

extension Date {
    static func startOfDay(_ value: Date) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Asia/Yekaterinburg") ?? .current
        return calendar.startOfDay(for: value)
    }

    static func monday(containing value: Date) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: "ru_RU")
        calendar.timeZone = TimeZone(identifier: "Asia/Yekaterinburg") ?? .current
        calendar.firstWeekday = 2
        let components = calendar.dateComponents([.yearForWeekOfYear, .weekOfYear], from: value)
        return calendar.date(from: components) ?? value
    }
}

extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}
