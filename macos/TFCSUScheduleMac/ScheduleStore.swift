import Foundation

@MainActor
final class ScheduleStore: ObservableObject {
    @Published private(set) var kind: ScheduleKind
    @Published private(set) var items: [SelectionItem] = []
    @Published private(set) var selected: SelectionItem?
    @Published private(set) var days: [ScheduleDay] = []
    @Published private(set) var rangeStart: Date
    @Published private(set) var rangeEnd: Date
    @Published private(set) var hidePastDays: Bool
    @Published private(set) var isLoading = false
    @Published private(set) var status = ""
    @Published private(set) var trackedSelections: [TrackedSelection]
    @Published private(set) var notificationsEnabled: Bool
    @Published private(set) var notificationLeadMinutes: Int
    @Published private(set) var notificationStatus: String
    @Published var showsSelection = false

    static let notificationLeadOptions = [0, 5, 10, 15, 20, 30, 45, 60]

    private let defaults = UserDefaults.standard
    private let api = APIClient.shared
    private let notificationManager = NotificationManager.shared
    private var started = false
    private var loadedDays: [ScheduleDay] = []

    init() {
        kind = ScheduleKind(rawValue: UserDefaults.standard.string(forKey: "scheduleKind") ?? "")
            ?? .group
        let savedWeek = UserDefaults.standard.object(forKey: "rangeStart") as? Date
            ?? UserDefaults.standard.object(forKey: "weekStart") as? Date
        let initialStart = Date.startOfDay(savedWeek ?? Date.monday(containing: Date()))
        rangeStart = initialStart
        let defaultEnd = Calendar.current.date(byAdding: .day, value: 6, to: initialStart)
            ?? initialStart
        let savedEnd = UserDefaults.standard.object(forKey: "rangeEnd") as? Date
        rangeEnd = max(Date.startOfDay(savedEnd ?? defaultEnd), initialStart)
        hidePastDays = UserDefaults.standard.bool(forKey: "hidePastDays")
        let savedLead = UserDefaults.standard.object(forKey: "notificationLeadMinutes") as? Int
            ?? 10
        if let data = UserDefaults.standard.data(forKey: "trackedSelections"),
           let saved = try? JSONDecoder().decode([TrackedSelection].self, from: data) {
            let containsIndividualLeads = (try? JSONSerialization.jsonObject(with: data))
                .flatMap { $0 as? [[String: Any]] }?
                .contains { $0["leadMinutes"] != nil } ?? false
            trackedSelections = containsIndividualLeads ? saved : saved.map {
                TrackedSelection(kind: $0.kind, item: $0.item, leadMinutes: savedLead)
            }
        } else {
            trackedSelections = []
        }
        notificationsEnabled = UserDefaults.standard.bool(forKey: "notificationsEnabled")
        notificationLeadMinutes = savedLead
        notificationStatus = UserDefaults.standard.string(forKey: "notificationStatus")
            ?? "Выберите, какие пары отслеживать"
    }

    var weekTitle: String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "ru_RU")
        formatter.dateFormat = "d MMM"
        return "\(formatter.string(from: rangeStart)) — \(formatter.string(from: rangeEnd))"
    }

    func start() async {
        guard !started else { return }
        started = true
        await loadTargets()
        if notificationsEnabled { await refreshNotifications() }
    }

    func changeKind(_ newKind: ScheduleKind) {
        guard newKind != kind else { return }
        kind = newKind
        items = []
        selected = nil
        days = []
        defaults.set(newKind.rawValue, forKey: "scheduleKind")
        Task { await loadTargets() }
    }

    func select(_ item: SelectionItem) {
        selected = item
        defaults.set(item.id, forKey: selectedKey)
        showsSelection = false
        Task { await loadSchedule() }
    }

    func moveWeek(byDays offset: Int) {
        rangeStart = Calendar.current.date(byAdding: .day, value: offset, to: rangeStart)
            ?? rangeStart
        rangeEnd = Calendar.current.date(byAdding: .day, value: offset, to: rangeEnd)
            ?? rangeEnd
        saveRange()
        Task { await loadSchedule() }
    }

    func goToCurrentWeek() {
        rangeStart = Date.monday(containing: Date())
        rangeEnd = Calendar.current.date(byAdding: .day, value: 6, to: rangeStart)
            ?? rangeStart
        saveRange()
        Task { await loadSchedule() }
    }

    func setRangeStart(_ date: Date) {
        rangeStart = Date.startOfDay(date)
        if rangeEnd < rangeStart { rangeEnd = rangeStart }
        saveRange()
        Task { await loadSchedule() }
    }

    func setRangeEnd(_ date: Date) {
        rangeEnd = max(Date.startOfDay(date), rangeStart)
        saveRange()
        Task { await loadSchedule() }
    }

    func setHidePastDays(_ value: Bool) {
        hidePastDays = value
        defaults.set(value, forKey: "hidePastDays")
        applyDayVisibility()
    }

    func refresh() async {
        if selected == nil { await loadTargets(force: true) }
        else { await loadSchedule(force: true) }
        if notificationsEnabled { await refreshNotifications() }
    }

    func trackedItems(for kind: ScheduleKind) -> [SelectionItem] {
        trackedSelections.filter { $0.kind == kind }.map(\.item)
    }

    func trackedSelections(for kind: ScheduleKind) -> [TrackedSelection] {
        trackedSelections.filter { $0.kind == kind }
    }

    func isTracked(_ item: SelectionItem, for kind: ScheduleKind) -> Bool {
        trackedSelections.contains { $0.kind == kind && $0.item.id == item.id }
    }

    func setTrackedItems(_ items: [SelectionItem],
                         leadMinutesByID: [Int: Int] = [:],
                         for kind: ScheduleKind) {
        let previous = Dictionary(uniqueKeysWithValues: trackedSelections
            .filter { $0.kind == kind }
            .map { ($0.item.id, $0.leadMinutes) })
        trackedSelections.removeAll { $0.kind == kind }
        trackedSelections.append(contentsOf: items.map {
            let lead = leadMinutesByID[$0.id] ?? previous[$0.id] ?? notificationLeadMinutes
            return TrackedSelection(kind: kind, item: $0,
                                    leadMinutes: normalizedLead(lead))
        })
        trackedSelections.sort { $0.id < $1.id }
        saveTrackedSelections()
        if trackedSelections.isEmpty {
            setNotificationStatus("Выберите, какие пары отслеживать")
        }
        if notificationsEnabled {
            Task { await refreshNotifications() }
        }
    }

    func setNotificationsEnabled(_ enabled: Bool) {
        notificationsEnabled = enabled
        defaults.set(enabled, forKey: "notificationsEnabled")
        if enabled {
            setNotificationStatus("Запрашиваем разрешение…")
            Task {
                let granted = await notificationManager.requestAuthorization()
                if granted {
                    await refreshNotifications()
                } else {
                    notificationsEnabled = false
                    defaults.set(false, forKey: "notificationsEnabled")
                    setNotificationStatus("Уведомления запрещены в настройках системы")
                }
            }
        } else {
            notificationManager.cancelAll()
            setNotificationStatus("Уведомления выключены")
        }
    }

    func setNotificationLeadMinutes(_ minutes: Int) {
        guard Self.notificationLeadOptions.contains(minutes) else { return }
        notificationLeadMinutes = minutes
        defaults.set(minutes, forKey: "notificationLeadMinutes")
        if notificationsEnabled {
            Task { await refreshNotifications() }
        }
    }

    func trackingCandidates(for kind: ScheduleKind) async -> [SelectionItem] {
        let cacheKey = "targetCache.\(kind.rawValue)"
        var cached: [SelectionItem] = []
        if let data = defaults.data(forKey: cacheKey),
           let values = try? APIClient.decodeTargets(kind: kind, data: data) {
            cached = values
        }
        do {
            let response = try await api.targets(for: kind)
            defaults.set(response.data, forKey: cacheKey)
            return response.items
        } catch {
            return cached
        }
    }

    func refreshNotifications() async {
        guard notificationsEnabled else { return }
        guard !trackedSelections.isEmpty else {
            notificationManager.cancelAll()
            setNotificationStatus("Выберите, какие пары отслеживать")
            return
        }

        setNotificationStatus("Обновляем уведомления…")
        let fromDate = Date()
        let toDate = Calendar.current.date(byAdding: .day, value: 13, to: fromDate) ?? fromDate
        let from = apiDate(fromDate)
        let to = apiDate(toDate)
        var snapshots: [TrackedScheduleSnapshot] = []
        var failures = 0

        for tracked in trackedSelections {
            do {
                let response = try await api.schedule(
                    kind: tracked.kind,
                    id: tracked.item.id,
                    from: from,
                    to: to
                )
                snapshots.append(TrackedScheduleSnapshot(
                    selection: tracked,
                    schedule: response.schedule
                ))
            } catch {
                failures += 1
            }
        }

        let count = await notificationManager.replaceNotifications(
            from: snapshots
        )
        var message = count == 0
            ? "Ближайших пар для уведомлений нет"
            : "Запланировано уведомлений: \(count)"
        if failures > 0 { message += " · не загружено: \(failures)" }
        setNotificationStatus(message)
    }

    func loadTargets(force: Bool = false) async {
        let requestedKind = kind
        isLoading = true
        let cacheKey = "targetCache.\(requestedKind.rawValue)"
        var usedCache = false
        if !force, let cached = defaults.data(forKey: cacheKey),
           let cachedItems = try? APIClient.decodeTargets(kind: requestedKind, data: cached) {
            applyItems(cachedItems, for: requestedKind)
            status = "Сохранённые данные · проверяем обновления…"
            usedCache = true
        }

        do {
            let response = try await api.targets(for: requestedKind)
            guard kind == requestedKind else { return }
            defaults.set(response.data, forKey: cacheKey)
            applyItems(response.items, for: requestedKind)
            await loadSchedule()
        } catch {
            guard kind == requestedKind else { return }
            isLoading = false
            status = usedCache
                ? "Офлайн · используется сохранённый список"
                : "Не удалось загрузить список: \(error.localizedDescription)"
        }
    }

    func loadSchedule(force: Bool = false) async {
        guard let selected else {
            isLoading = false
            return
        }
        let requestedKind = kind
        let requestedID = selected.id
        let from = apiDate(rangeStart)
        let to = apiDate(rangeEnd)
        let cacheKey = "scheduleCache.\(requestedKind.rawValue).\(requestedID).\(from).\(to)"
        isLoading = true
        var usedCache = false

        if !force, let cached = defaults.data(forKey: cacheKey),
           let schedule = try? APIClient.decodeSchedule(data: cached) {
            applySchedule(schedule, cached: true)
            usedCache = true
        }

        do {
            let response = try await api.schedule(kind: requestedKind, id: requestedID,
                                                  from: from, to: to)
            guard kind == requestedKind, self.selected?.id == requestedID,
                  apiDate(rangeStart) == from, apiDate(rangeEnd) == to else { return }
            defaults.set(response.data, forKey: cacheKey)
            applySchedule(response.schedule, cached: false)
        } catch {
            guard kind == requestedKind, self.selected?.id == requestedID,
                  apiDate(rangeStart) == from, apiDate(rangeEnd) == to else { return }
            isLoading = false
            if force, let cached = defaults.data(forKey: cacheKey),
               let schedule = try? APIClient.decodeSchedule(data: cached) {
                applySchedule(schedule, cached: true)
                status = "Офлайн · показаны последние сохранённые данные"
            } else if usedCache {
                status = "Офлайн · показаны последние сохранённые данные"
            } else {
                loadedDays = []
                days = []
                status = "Не удалось загрузить расписание: \(error.localizedDescription)"
            }
        }
    }

    private func applyItems(_ values: [SelectionItem], for requestedKind: ScheduleKind) {
        guard kind == requestedKind else { return }
        items = values
        let savedID = defaults.integer(forKey: selectedKey)
        if let current = selected, let refreshed = values.first(where: { $0.id == current.id }) {
            selected = refreshed
        } else if let saved = values.first(where: { $0.id == savedID }) {
            selected = saved
        } else {
            selected = firstUseful(values)
            if let selected { defaults.set(selected.id, forKey: selectedKey) }
        }
    }

    private func firstUseful(_ values: [SelectionItem]) -> SelectionItem? {
        values.first {
            switch kind {
            case .group: true
            case .teacher: $0.title.trimmingCharacters(in: .whitespaces) != "-"
            case .auditorium: !$0.title.contains("не указана")
            }
        } ?? values.first
    }

    private func applySchedule(_ schedule: ScheduleEnvelope, cached: Bool) {
        loadedDays = schedule.days
        applyDayVisibility()
        isLoading = false
        var pieces = [cached ? "Сохранённые данные" : "Обновлено сейчас"]
        if let updated = schedule.updatedAt, !updated.isEmpty {
            pieces.append("изменено \(updated)")
        }
        status = pieces.joined(separator: " · ")
    }

    private var selectedKey: String { "selectedID.\(kind.rawValue)" }

    private func normalizedLead(_ value: Int) -> Int {
        Self.notificationLeadOptions.contains(value) ? value : 10
    }

    private func saveRange() {
        defaults.set(rangeStart, forKey: "rangeStart")
        defaults.set(rangeEnd, forKey: "rangeEnd")
        defaults.set(rangeStart, forKey: "weekStart")
    }

    private func applyDayVisibility() {
        guard hidePastDays else {
            days = loadedDays
            return
        }
        let today = apiDate(Date())
        days = loadedDays.filter { $0.date >= today }
    }

    private func saveTrackedSelections() {
        if let data = try? JSONEncoder().encode(trackedSelections) {
            defaults.set(data, forKey: "trackedSelections")
        }
    }

    private func setNotificationStatus(_ value: String) {
        notificationStatus = value
        defaults.set(value, forKey: "notificationStatus")
    }

    private func apiDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "Asia/Yekaterinburg")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }
}
