import SwiftUI

struct ContentView: View {
    @StateObject private var store = ScheduleStore()
    @State private var showsSettings = false
    @State private var snapshotFile: SnapshotFile?
    @State private var snapshotFailed = false

    var body: some View {
        VStack(spacing: 0) {
            header
            scheduleList
        }
        .background(Color(.systemGroupedBackground))
        .task { await store.start() }
        .sheet(isPresented: $showsSettings) {
            SettingsView(store: store)
        }
        .sheet(item: $snapshotFile) { file in
            ShareSheet(items: [file.url])
        }
        .alert("Не удалось создать снимок", isPresented: $snapshotFailed) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Попробуйте сократить выбранный диапазон и повторить.")
        }
    }

    private var header: some View {
        HStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Расписание ТФ ЧелГУ")
                    .font(.title2.bold())
                Text("Актуальное расписание занятий")
                    .font(.caption)
                    .foregroundStyle(.white.opacity(0.78))
            }
            Spacer()
            Button {
                showsSettings = true
            } label: {
                Image(systemName: "gearshape.fill")
                    .font(.title3)
                    .frame(width: 44, height: 44)
                    .background(.white.opacity(0.14), in: Circle())
            }
            .accessibilityLabel("Настройки расписания")
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 18)
        .padding(.vertical, 11)
        .frame(maxWidth: .infinity)
        .background(Color.brandHeader.ignoresSafeArea(edges: .top))
    }

    private var scheduleList: some View {
        List {
            ForEach(store.days) { day in
                Section {
                    if day.lessons.isEmpty {
                        EmptyLessonRow()
                    } else {
                        ForEach(Array(day.lessons.enumerated()), id: \.offset) { _, lesson in
                            LessonRow(lesson: lesson, kind: store.kind)
                        }
                    }
                } header: {
                    DayHeader(day: day)
                }
            }

            if !store.days.isEmpty {
                Section {
                    Button(action: createSnapshot) {
                        Label("Снимок расписания", systemImage: "camera.fill")
                            .font(.headline)
                            .foregroundStyle(Color.brand)
                            .frame(maxWidth: .infinity, minHeight: 44)
                    }
                    .accessibilityHint("Создаёт изображение всего открытого расписания")
                }
                .listRowBackground(Color.clear)
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .refreshable { await store.refresh() }
        .overlay {
            if store.days.isEmpty && !store.isLoading {
                ContentUnavailableView(
                    "Нет данных",
                    systemImage: "calendar.badge.exclamationmark",
                    description: Text(store.status.isEmpty ? "Выберите расписание" : store.status)
                )
            }
        }
    }

    private func createSnapshot() {
        if let file = ScheduleSnapshotExporter.makeFile(
            title: store.selected?.title ?? store.kind.label,
            subtitle: store.selected?.subtitle ?? "",
            period: store.weekTitle,
            days: store.days,
            kind: store.kind
        ) {
            snapshotFile = file
        } else {
            snapshotFailed = true
        }
    }
}

private struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var store: ScheduleStore
    @State private var trackingKind: ScheduleKind?

    var body: some View {
        NavigationStack {
            Form {
                Section("Вид расписания") {
                    Picker("Тип", selection: Binding(
                        get: { store.kind },
                        set: { store.changeKind($0) }
                    )) {
                        ForEach(ScheduleKind.allCases) { kind in
                            Text(kind == .teacher ? "Препод." : kind.label).tag(kind)
                        }
                    }
                    .pickerStyle(.segmented)
                }

                Section("Выбор") {
                    Button {
                        store.showsSelection = true
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: selectionIcon)
                                .font(.title3)
                                .foregroundStyle(Color.brand)
                                .frame(width: 28)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(store.selected?.title ?? "Выберите расписание")
                                    .foregroundStyle(.primary)
                                if let subtitle = store.selected?.subtitle, !subtitle.isEmpty {
                                    Text(subtitle)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .disabled(store.items.isEmpty)
                    .buttonStyle(.plain)
                }

                Section("Период") {
                    DatePicker("Начало", selection: Binding(
                        get: { store.rangeStart },
                        set: { store.setRangeStart($0) }
                    ), displayedComponents: .date)
                    DatePicker("Окончание", selection: Binding(
                        get: { store.rangeEnd },
                        set: { store.setRangeEnd($0) }
                    ), displayedComponents: .date)
                    HStack {
                        Button { store.moveWeek(byDays: -7) } label: {
                            Image(systemName: "chevron.left")
                                .frame(width: 38, height: 34)
                        }
                        Spacer()
                        Text(store.weekTitle)
                            .font(.headline)
                            .foregroundStyle(.primary)
                        Spacer()
                        Button { store.moveWeek(byDays: 7) } label: {
                            Image(systemName: "chevron.right")
                                .frame(width: 38, height: 34)
                        }
                    }
                    Button("Перейти к текущей неделе") {
                        store.goToCurrentWeek()
                    }
                    .frame(maxWidth: .infinity, alignment: .center)
                    Toggle("Скрывать прошедшие дни", isOn: Binding(
                        get: { store.hidePastDays },
                        set: { store.setHidePastDays($0) }
                    ))
                }

                Section("Обновление") {
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: store.isLoading ? "arrow.triangle.2.circlepath" : "checkmark.circle")
                            .foregroundStyle(Color.brand)
                        Text(store.status.isEmpty ? "Данные ещё не загружены" : store.status)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Spacer()
                        if store.isLoading { ProgressView().controlSize(.small) }
                    }
                    Button {
                        Task { await store.refresh() }
                    } label: {
                        Label("Обновить расписание", systemImage: "arrow.clockwise")
                            .frame(maxWidth: .infinity, alignment: .center)
                    }
                    .disabled(store.isLoading)
                }

                Section("Уведомления о парах") {
                    Toggle("Уведомлять перед началом", isOn: Binding(
                        get: { store.notificationsEnabled },
                        set: { store.setNotificationsEnabled($0) }
                    ))

                    Text("Время задаётся отдельно для каждой выбранной группы, преподавателя или аудитории.")
                        .font(.caption)
                        .foregroundStyle(.secondary)

                    ForEach(ScheduleKind.allCases) { kind in
                        Button {
                            trackingKind = kind
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: trackingIcon(kind))
                                    .foregroundStyle(Color.brand)
                                    .frame(width: 26)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(trackingTitle(kind))
                                        .foregroundStyle(.primary)
                                    Text(trackingSummary(kind))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(2)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        .buttonStyle(.plain)
                    }

                    HStack(alignment: .top, spacing: 9) {
                        Image(systemName: "bell.badge")
                            .foregroundStyle(Color.brand)
                        Text(store.notificationStatus)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                Section {
                    Text("Источник: tfcsu.ru:8100")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Настройки")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") { dismiss() }
                }
            }
        }
        .sheet(isPresented: $store.showsSelection) {
            SelectionSheet(items: store.items, selected: store.selected) { store.select($0) }
        }
        .sheet(item: $trackingKind) { kind in
            TrackingSelectionSheet(kind: kind, store: store)
        }
    }

    private var selectionIcon: String {
        switch store.kind {
        case .group: "person.3.fill"
        case .teacher: "person.fill"
        case .auditorium: "door.left.hand.open"
        }
    }

    private func trackingTitle(_ kind: ScheduleKind) -> String {
        switch kind {
        case .group: "Отслеживаемые группы"
        case .teacher: "Отслеживаемые преподаватели"
        case .auditorium: "Отслеживаемые аудитории"
        }
    }

    private func trackingIcon(_ kind: ScheduleKind) -> String {
        switch kind {
        case .group: "person.3.fill"
        case .teacher: "person.fill"
        case .auditorium: "door.left.hand.open"
        }
    }

    private func trackingSummary(_ kind: ScheduleKind) -> String {
        let values = store.trackedSelections(for: kind)
        guard !values.isEmpty else { return "Не выбрано" }
        if values.count <= 2 {
            return values.map {
                "\($0.item.title) — \($0.leadMinutes == 0 ? "при начале" : "за \($0.leadMinutes) мин.")"
            }.joined(separator: ", ")
        }
        return "Выбрано: \(values.count)"
    }
}

private struct DayHeader: View {
    let day: ScheduleDay

    var body: some View {
        HStack {
            Text("\(day.weekday), \(formattedDate)")
                .font(.headline)
                .foregroundStyle(Color.brand)
                .textCase(nil)
            Spacer()
            Text("Неделя \(day.weekNumber)")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .textCase(nil)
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

private struct EmptyLessonRow: View {
    var body: some View {
        Label("Занятий нет", systemImage: "checkmark.circle")
            .font(.subheadline)
            .foregroundStyle(.secondary)
            .padding(.vertical, 7)
    }
}

private struct LessonRow: View {
    let lesson: Lesson
    let kind: ScheduleKind

    var body: some View {
        HStack(alignment: .top, spacing: 13) {
            Text(lesson.number.isEmpty ? "—" : lesson.number)
                .font(.headline)
                .foregroundStyle(.white)
                .frame(width: 44, height: 44)
                .background(Color.brandHeader, in: RoundedRectangle(cornerRadius: 11))

            VStack(alignment: .leading, spacing: 4) {
                Text(lesson.discipline)
                    .font(.body.weight(.semibold))
                Text([lesson.time, lesson.format].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                if let peopleLine, !peopleLine.isEmpty {
                    Text(peopleLine)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                if kind != .auditorium, let room = lesson.auditorium, !room.isEmpty {
                    Label("Аудитория \(room)", systemImage: "door.left.hand.open")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                if lesson.isSpecial {
                    Label("По специальному объявлению", systemImage: "star.fill")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(.orange)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 5)
        .accessibilityElement(children: .combine)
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

private struct SelectionSheet: View {
    @Environment(\.dismiss) private var dismiss
    let items: [SelectionItem]
    let selected: SelectionItem?
    let onSelect: (SelectionItem) -> Void
    @State private var query = ""

    var body: some View {
        NavigationStack {
            List(filteredItems) { item in
                Button {
                    onSelect(item)
                    dismiss()
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(item.title).foregroundStyle(.primary)
                            if !item.subtitle.isEmpty {
                                Text(item.subtitle)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Spacer()
                        if item.id == selected?.id {
                            Image(systemName: "checkmark.circle.fill")
                                .foregroundStyle(Color.brand)
                        }
                    }
                }
            }
            .navigationTitle("Выбор расписания")
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, prompt: "Поиск")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
            }
        }
    }

    private var filteredItems: [SelectionItem] {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return items }
        return items.filter {
            "\($0.title) \($0.subtitle)".localizedCaseInsensitiveContains(query)
        }
    }
}

private struct TrackingSelectionSheet: View {
    @Environment(\.dismiss) private var dismiss
    let kind: ScheduleKind
    @ObservedObject var store: ScheduleStore
    @State private var items: [SelectionItem]
    @State private var selectedIDs: Set<Int>
    @State private var leadMinutesByID: [Int: Int]
    @State private var query = ""
    @State private var isLoading = true

    init(kind: ScheduleKind, store: ScheduleStore) {
        self.kind = kind
        self.store = store
        let tracked = store.trackedSelections(for: kind)
        _items = State(initialValue: tracked.map(\.item))
        _selectedIDs = State(initialValue: Set(tracked.map(\.item.id)))
        _leadMinutesByID = State(initialValue: Dictionary(uniqueKeysWithValues:
            tracked.map { ($0.item.id, $0.leadMinutes) }))
    }

    var body: some View {
        NavigationStack {
            List(filteredItems) { item in
                VStack(alignment: .leading, spacing: 7) {
                    Button {
                        if selectedIDs.contains(item.id) {
                            selectedIDs.remove(item.id)
                        } else {
                            selectedIDs.insert(item.id)
                            leadMinutesByID[item.id] = leadMinutesByID[item.id]
                                ?? store.notificationLeadMinutes
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(item.title).foregroundStyle(.primary)
                                if !item.subtitle.isEmpty {
                                    Text(item.subtitle)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            Spacer()
                            Image(systemName: selectedIDs.contains(item.id)
                                  ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(selectedIDs.contains(item.id)
                                                 ? Color.brand : Color.secondary)
                        }
                    }
                    .buttonStyle(.plain)

                    if selectedIDs.contains(item.id) {
                        Picker("Напомнить", selection: Binding(
                            get: { leadMinutesByID[item.id] ?? store.notificationLeadMinutes },
                            set: { leadMinutesByID[item.id] = $0 }
                        )) {
                            ForEach(ScheduleStore.notificationLeadOptions, id: \.self) { minutes in
                                Text(minutes == 0 ? "При начале" : "За \(minutes) мин.")
                                    .tag(minutes)
                            }
                        }
                        .pickerStyle(.menu)
                    }
                }
            }
            .overlay {
                if isLoading && items.isEmpty {
                    ProgressView("Загружаем список…")
                } else if !isLoading && items.isEmpty {
                    ContentUnavailableView("Список недоступен",
                                           systemImage: "wifi.exclamationmark")
                }
            }
            .navigationTitle(trackingNavigationTitle)
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, prompt: "Поиск")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Отмена") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") {
                        store.setTrackedItems(
                            items.filter { selectedIDs.contains($0.id) },
                            leadMinutesByID: leadMinutesByID,
                            for: kind
                        )
                        dismiss()
                    }
                }
            }
        }
        .task {
            let loaded = await store.trackingCandidates(for: kind)
            var unique = Dictionary(uniqueKeysWithValues: items.map { ($0.id, $0) })
            for item in loaded { unique[item.id] = item }
            items = unique.values.sorted {
                $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending
            }
            isLoading = false
        }
    }

    private var filteredItems: [SelectionItem] {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return items
        }
        return items.filter {
            "\($0.title) \($0.subtitle)".localizedCaseInsensitiveContains(query)
        }
    }

    private var trackingNavigationTitle: String {
        switch kind {
        case .group: "Группы"
        case .teacher: "Преподаватели"
        case .auditorium: "Аудитории"
        }
    }
}

#Preview {
    ContentView()
}
