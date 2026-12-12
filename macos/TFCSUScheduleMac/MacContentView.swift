import AppKit
import ImageIO
import SwiftUI
import UniformTypeIdentifiers

struct MacContentView: View {
    @Environment(\.openSettings) private var openSettings
    @ObservedObject var store: ScheduleStore
    @State private var snapshotFailed = false

    var body: some View {
        VStack(spacing: 0) {
            header
            scheduleContent
        }
        .frame(minWidth: 760, minHeight: 520)
        .background(Color(nsColor: .windowBackgroundColor))
        .task { await store.start() }
        .alert("Не удалось сохранить снимок", isPresented: $snapshotFailed) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Попробуйте сократить выбранный диапазон и повторить.")
        }
    }

    private var header: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 3) {
                Text("Расписание ТФ ЧелГУ")
                    .font(.title2.bold())
                Text("Актуальное расписание занятий")
                    .font(.subheadline)
                    .foregroundStyle(.white.opacity(0.78))
            }
            Spacer()
            Button {
                openSettings()
            } label: {
                Image(systemName: "gearshape.fill")
                    .font(.title3)
                    .frame(width: 38, height: 38)
                    .background(.white.opacity(0.14), in: Circle())
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Настройки расписания")
            .help("Настройки расписания (⌘,)")
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 22)
        .padding(.vertical, 14)
        .frame(maxWidth: .infinity)
        .background(Color.brandHeader)
    }

    @ViewBuilder
    private var scheduleContent: some View {
        if store.days.isEmpty {
            ZStack {
                Color(nsColor: .windowBackgroundColor)
                if store.isLoading {
                    VStack(spacing: 12) {
                        ProgressView()
                            .controlSize(.large)
                        Text("Загружаем расписание…")
                            .foregroundStyle(.secondary)
                    }
                } else {
                    ContentUnavailableView(
                        "Нет данных",
                        systemImage: "calendar.badge.exclamationmark",
                        description: Text(store.status.isEmpty
                                          ? "Выберите расписание в настройках"
                                          : store.status)
                    )
                }
            }
        } else {
            ScrollView {
                LazyVStack(spacing: 16) {
                    ForEach(store.days) { day in
                        DayCard(day: day, kind: store.kind)
                    }
                    Button(action: saveSnapshot) {
                        Label("Сохранить снимок расписания", systemImage: "camera.fill")
                            .font(.headline)
                            .frame(maxWidth: .infinity, minHeight: 40)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Color.brandHeader)
                    .padding(.top, 4)
                }
                .padding(20)
            }
            .refreshable { await store.refresh() }
        }
    }

    @MainActor
    private func saveSnapshot() {
        let panel = NSSavePanel()
        panel.allowedContentTypes = [.png]
        panel.canCreateDirectories = true
        panel.nameFieldStringValue = "Расписание_\(snapshotDate).png"
        guard panel.runModal() == .OK, let url = panel.url else { return }

        let content = MacScheduleSnapshotView(
            title: store.selected?.title ?? store.kind.label,
            subtitle: store.selected?.subtitle ?? "",
            period: store.weekTitle,
            days: store.days,
            kind: store.kind
        )
        .environment(\.colorScheme, .light)
        let renderer = ImageRenderer(content: content)
        renderer.scale = 1.5
        renderer.proposedSize = ProposedViewSize(width: 900, height: nil)
        guard let image = renderer.cgImage,
              let destination = CGImageDestinationCreateWithURL(
                url as CFURL, UTType.png.identifier as CFString, 1, nil
              ) else {
            snapshotFailed = true
            return
        }
        CGImageDestinationAddImage(destination, image, nil)
        snapshotFailed = !CGImageDestinationFinalize(destination)
    }

    private var snapshotDate: String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd_HH-mm"
        return formatter.string(from: Date())
    }
}

private struct MacScheduleSnapshotView: View {
    let title: String
    let subtitle: String
    let period: String
    let days: [ScheduleDay]
    let kind: ScheduleKind

    var body: some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 7) {
                Text("Расписание ТФ ЧелГУ")
                    .font(.system(size: 30, weight: .bold))
                Text(title)
                    .font(.system(size: 23, weight: .semibold))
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
            .padding(28)
            .background(Color.brandHeader)

            VStack(spacing: 18) {
                ForEach(days) { day in
                    DayCard(day: day, kind: kind)
                }
            }
            .padding(24)
        }
        .frame(width: 900)
        .fixedSize(horizontal: false, vertical: true)
        .background(Color(red: 243 / 255, green: 246 / 255, blue: 248 / 255))
    }
}

struct MacSettingsView: View {
    @ObservedObject var store: ScheduleStore
    @State private var trackingKind: ScheduleKind?

    var body: some View {
        Form {
            Section("Вид расписания") {
                Picker("Тип", selection: Binding(
                    get: { store.kind },
                    set: { store.changeKind($0) }
                )) {
                    ForEach(ScheduleKind.allCases) { kind in
                        Text(kind.label).tag(kind)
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
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(store.items.isEmpty)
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
                            .frame(width: 34, height: 28)
                    }
                    Spacer()
                    Text(store.weekTitle)
                        .font(.headline)
                    Spacer()
                    Button { store.moveWeek(byDays: 7) } label: {
                        Image(systemName: "chevron.right")
                            .frame(width: 34, height: 28)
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
                    Image(systemName: store.isLoading
                          ? "arrow.triangle.2.circlepath"
                          : "checkmark.circle")
                        .foregroundStyle(Color.brand)
                    Text(store.status.isEmpty ? "Данные ещё не загружены" : store.status)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    Spacer()
                    if store.isLoading {
                        ProgressView().controlSize(.small)
                    }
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
                        .contentShape(Rectangle())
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
        .formStyle(.grouped)
        .padding(.top, 8)
        .frame(width: 580, height: 650)
        .task { await store.start() }
        .sheet(isPresented: $store.showsSelection) {
            MacSelectionView(items: store.items, selected: store.selected) {
                store.select($0)
            }
        }
        .sheet(item: $trackingKind) { kind in
            MacTrackingSelectionView(kind: kind, store: store)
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
                let lead = $0.leadMinutes == 0 ? "при начале" : "за \($0.leadMinutes) мин."
                return "\($0.item.title) — \(lead)"
            }.joined(separator: ", ")
        }
        return "Выбрано: \(values.count)"
    }
}

private struct DayCard: View {
    let day: ScheduleDay
    let kind: ScheduleKind

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("\(day.weekday), \(formattedDate)")
                    .font(.headline)
                    .foregroundStyle(Color.brand)
                Spacer()
                Text("Неделя \(day.weekNumber)")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)

            Divider()

            if day.lessons.isEmpty {
                Label("Занятий нет", systemImage: "checkmark.circle")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
            } else {
                ForEach(Array(day.lessons.enumerated()), id: \.offset) { index, lesson in
                    MacLessonRow(lesson: lesson, kind: kind)
                    if index < day.lessons.count - 1 {
                        Divider().padding(.leading, 74)
                    }
                }
            }
        }
        .background(Color(nsColor: .controlBackgroundColor))
        .clipShape(RoundedRectangle(cornerRadius: 13))
        .overlay {
            RoundedRectangle(cornerRadius: 13)
                .stroke(Color.primary.opacity(0.08), lineWidth: 1)
        }
        .shadow(color: .black.opacity(0.035), radius: 5, y: 2)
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

private struct MacLessonRow: View {
    let lesson: Lesson
    let kind: ScheduleKind

    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Text(lesson.number.isEmpty ? "—" : lesson.number)
                .font(.headline)
                .foregroundStyle(.white)
                .frame(width: 44, height: 44)
                .background(Color.brandHeader, in: RoundedRectangle(cornerRadius: 10))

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
        .padding(.horizontal, 16)
        .padding(.vertical, 11)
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

private struct MacSelectionView: View {
    @Environment(\.dismiss) private var dismiss
    let items: [SelectionItem]
    let selected: SelectionItem?
    let onSelect: (SelectionItem) -> Void
    @State private var query = ""

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Выбор расписания")
                    .font(.title2.bold())
                Spacer()
                Button("Закрыть") { dismiss() }
                    .keyboardShortcut(.cancelAction)
            }
            .padding(18)

            TextField("Поиск", text: $query)
                .textFieldStyle(.roundedBorder)
                .padding(.horizontal, 18)
                .padding(.bottom, 12)

            Divider()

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
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .listStyle(.inset)
        }
        .frame(width: 560, height: 560)
    }

    private var filteredItems: [SelectionItem] {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return items
        }
        return items.filter {
            "\($0.title) \($0.subtitle)".localizedCaseInsensitiveContains(query)
        }
    }
}

private struct MacTrackingSelectionView: View {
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
        VStack(spacing: 0) {
            HStack {
                Text(navigationTitle)
                    .font(.title2.bold())
                Spacer()
                Button("Отмена") { dismiss() }
                    .keyboardShortcut(.cancelAction)
                Button("Готово") {
                    store.setTrackedItems(
                        items.filter { selectedIDs.contains($0.id) },
                        leadMinutesByID: leadMinutesByID,
                        for: kind
                    )
                    dismiss()
                }
                .keyboardShortcut(.defaultAction)
            }
            .padding(18)

            TextField("Поиск", text: $query)
                .textFieldStyle(.roundedBorder)
                .padding(.horizontal, 18)
                .padding(.bottom, 12)

            Divider()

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
                        .contentShape(Rectangle())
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
            .listStyle(.inset)
            .overlay {
                if isLoading && items.isEmpty {
                    ProgressView("Загружаем список…")
                } else if !isLoading && items.isEmpty {
                    ContentUnavailableView("Список недоступен",
                                           systemImage: "wifi.exclamationmark")
                }
            }
        }
        .frame(width: 580, height: 600)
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

    private var navigationTitle: String {
        switch kind {
        case .group: "Отслеживаемые группы"
        case .teacher: "Отслеживаемые преподаватели"
        case .auditorium: "Отслеживаемые аудитории"
        }
    }
}

#Preview {
    MacContentView(store: ScheduleStore())
        .frame(width: 1_000, height: 720)
}
