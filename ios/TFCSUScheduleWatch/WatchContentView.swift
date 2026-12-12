import SwiftUI

struct WatchContentView: View {
    @StateObject private var store = ScheduleStore()
    @State private var showsSettings = false
    @State private var snapshotFile: SnapshotFile?
    @State private var snapshotFailed = false

    var body: some View {
        NavigationStack {
            List {
                header
                    .listRowInsets(EdgeInsets(top: 2, leading: 4, bottom: 5, trailing: 4))
                    .listRowBackground(Color.clear)

                if store.days.isEmpty {
                    emptyState
                } else {
                    ForEach(store.days) { day in
                        Section {
                            if day.lessons.isEmpty {
                                Label("Занятий нет", systemImage: "checkmark.circle")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            } else {
                                ForEach(Array(day.lessons.enumerated()), id: \.offset) { _, lesson in
                                    WatchLessonRow(lesson: lesson, kind: store.kind)
                                }
                            }
                        } header: {
                            WatchDayHeader(day: day)
                        }
                    }
                }

                if !store.status.isEmpty {
                    Text(store.status)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .listRowBackground(Color.clear)
                }

                if !store.days.isEmpty {
                    if let snapshotFile {
                        ShareLink(item: snapshotFile.url) {
                            Label("Отправить снимок", systemImage: "square.and.arrow.up")
                                .frame(maxWidth: .infinity)
                        }
                        .listRowBackground(Color.clear)
                    } else {
                        Button(action: createSnapshot) {
                            Label("Снимок расписания", systemImage: "camera.fill")
                                .frame(maxWidth: .infinity)
                        }
                        .listRowBackground(Color.clear)
                    }
                    if snapshotFailed {
                        Text("Не удалось создать снимок. Сократите период.")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                            .listRowBackground(Color.clear)
                    }
                }
            }
            .listStyle(.carousel)
            .refreshable { await store.refresh() }
            .navigationTitle("Расписание")
            .navigationBarTitleDisplayMode(.inline)
        }
        .containerBackground(Color.black, for: .navigation)
        .task { await store.start() }
        .sheet(isPresented: $showsSettings) {
            WatchSettingsView(store: store)
        }
        .onChange(of: store.days) {
            snapshotFile = nil
            snapshotFailed = false
        }
    }

    private var header: some View {
        HStack(spacing: 7) {
            VStack(alignment: .leading, spacing: 1) {
                Text("ТФ ЧелГУ")
                    .font(.headline.weight(.bold))
                Text(store.selected?.title ?? "Выберите расписание")
                    .font(.caption2)
                    .foregroundStyle(.white.opacity(0.78))
                    .lineLimit(1)
            }
            Spacer(minLength: 2)
            Button {
                showsSettings = true
            } label: {
                Image(systemName: "gearshape.fill")
                    .font(.body)
                    .frame(width: 31, height: 31)
                    .background(.white.opacity(0.14), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Настройки расписания")
        }
        .foregroundStyle(.white)
        .padding(.leading, 10)
        .padding(.trailing, 7)
        .padding(.vertical, 7)
        .background(Color.brandHeader, in: RoundedRectangle(cornerRadius: 16))
    }

    @ViewBuilder private var emptyState: some View {
        if store.isLoading {
            HStack {
                Spacer()
                ProgressView()
                Spacer()
            }
        } else {
            VStack(spacing: 6) {
                Image(systemName: "calendar.badge.exclamationmark")
                    .font(.title2)
                    .foregroundStyle(Color.brand)
                Text("Нет данных")
                    .font(.headline)
                Text(store.status.isEmpty ? "Выберите расписание" : store.status)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .listRowBackground(Color.clear)
        }
    }

    private func createSnapshot() {
        snapshotFile = ScheduleSnapshotExporter.makeFile(
            title: store.selected?.title ?? store.kind.label,
            subtitle: store.selected?.subtitle ?? "",
            period: store.weekTitle,
            days: store.days,
            kind: store.kind
        )
        snapshotFailed = snapshotFile == nil
    }
}

private struct WatchSettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var store: ScheduleStore

    var body: some View {
        NavigationStack {
            List {
                Section("Расписание") {
                    Picker("Вид", selection: Binding(
                        get: { store.kind },
                        set: { store.changeKind($0) }
                    )) {
                        ForEach(ScheduleKind.allCases) { kind in
                            Label(kind.label, systemImage: icon(kind)).tag(kind)
                        }
                    }

                    NavigationLink {
                        WatchSelectionView(store: store)
                    } label: {
                        Label {
                            Text(store.selected?.title ?? "Выбрать")
                                .lineLimit(2)
                        } icon: {
                            Image(systemName: icon(store.kind))
                                .foregroundStyle(Color.brand)
                        }
                    }
                    .disabled(store.items.isEmpty)
                }

                Section("Период") {
                    DatePicker("С", selection: Binding(
                        get: { store.rangeStart },
                        set: { store.setRangeStart($0) }
                    ), displayedComponents: .date)
                    DatePicker("По", selection: Binding(
                        get: { store.rangeEnd },
                        set: { store.setRangeEnd($0) }
                    ), displayedComponents: .date)
                    HStack {
                        Button { store.moveWeek(byDays: -7) } label: {
                            Image(systemName: "chevron.left")
                        }
                        Spacer()
                        Text(store.weekTitle)
                            .font(.caption.weight(.semibold))
                            .multilineTextAlignment(.center)
                        Spacer()
                        Button { store.moveWeek(byDays: 7) } label: {
                            Image(systemName: "chevron.right")
                        }
                    }
                    Button("Текущая неделя") { store.goToCurrentWeek() }
                    Toggle("Скрывать прошедшие", isOn: Binding(
                        get: { store.hidePastDays },
                        set: { store.setHidePastDays($0) }
                    ))
                    Button {
                        Task { await store.refresh() }
                    } label: {
                        Label("Обновить", systemImage: "arrow.clockwise")
                    }
                    .disabled(store.isLoading)
                }

                Section("Уведомления") {
                    Toggle("Перед парой", isOn: Binding(
                        get: { store.notificationsEnabled },
                        set: { store.setNotificationsEnabled($0) }
                    ))

                    Text("Время задаётся отдельно для каждого выбранного объекта")
                        .font(.caption2)
                        .foregroundStyle(.secondary)

                    ForEach(ScheduleKind.allCases) { kind in
                        NavigationLink {
                            WatchTrackingView(kind: kind, store: store)
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Label(trackingTitle(kind), systemImage: icon(kind))
                                Text(trackingSummary(kind))
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(2)
                            }
                        }
                    }

                    Text(store.notificationStatus)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                Section {
                    Text("Источник: tfcsu.ru:8100")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Настройки")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") { dismiss() }
                }
            }
        }
    }

    private func trackingTitle(_ kind: ScheduleKind) -> String {
        switch kind {
        case .group: "Группы"
        case .teacher: "Преподаватели"
        case .auditorium: "Аудитории"
        }
    }

    private func trackingSummary(_ kind: ScheduleKind) -> String {
        let values = store.trackedSelections(for: kind)
        guard !values.isEmpty else { return "Не выбрано" }
        if values.count == 1 {
            let value = values[0]
            let lead = value.leadMinutes == 0 ? "при начале" : "за \(value.leadMinutes) мин."
            return "\(value.item.title) · \(lead)"
        }
        return "Выбрано: \(values.count)"
    }
}

private struct WatchSelectionView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var store: ScheduleStore
    @State private var search = ""

    var body: some View {
        List(filteredItems) { item in
            Button {
                store.select(item)
                dismiss()
            } label: {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.title)
                        if !item.subtitle.isEmpty {
                            Text(item.subtitle)
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                        }
                    }
                    Spacer()
                    if store.selected?.id == item.id {
                        Image(systemName: "checkmark")
                            .foregroundStyle(Color.brand)
                    }
                }
            }
            .buttonStyle(.plain)
        }
        .navigationTitle(store.kind.label)
        .searchable(text: $search, prompt: "Поиск")
    }

    private var filteredItems: [SelectionItem] {
        guard !search.isEmpty else { return store.items }
        return store.items.filter {
            $0.title.localizedCaseInsensitiveContains(search)
                || $0.subtitle.localizedCaseInsensitiveContains(search)
        }
    }
}

private struct WatchTrackingView: View {
    @Environment(\.dismiss) private var dismiss
    let kind: ScheduleKind
    @ObservedObject var store: ScheduleStore
    @State private var candidates: [SelectionItem] = []
    @State private var selectedIDs: Set<Int> = []
    @State private var leadMinutesByID: [Int: Int] = [:]
    @State private var search = ""
    @State private var loading = true

    var body: some View {
        List {
            if loading {
                HStack {
                    Spacer()
                    ProgressView()
                    Spacer()
                }
            } else {
                ForEach(filteredCandidates) { item in
                    VStack(alignment: .leading, spacing: 5) {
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
                                Text(item.title)
                                    .lineLimit(2)
                                Spacer()
                                Image(systemName: selectedIDs.contains(item.id)
                                      ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(selectedIDs.contains(item.id)
                                                     ? Color.brand : Color.secondary)
                            }
                        }
                        .buttonStyle(.plain)

                        if selectedIDs.contains(item.id) {
                            Picker("Уведомить", selection: Binding(
                                get: { leadMinutesByID[item.id] ?? store.notificationLeadMinutes },
                                set: { leadMinutesByID[item.id] = $0 }
                            )) {
                                ForEach(ScheduleStore.notificationLeadOptions, id: \.self) { minutes in
                                    Text(minutes == 0 ? "При начале" : "За \(minutes) мин.")
                                        .tag(minutes)
                                }
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(kind.label)
        .searchable(text: $search, prompt: "Поиск")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Сохранить") {
                    store.setTrackedItems(
                        candidates.filter { selectedIDs.contains($0.id) },
                        leadMinutesByID: leadMinutesByID,
                        for: kind
                    )
                    dismiss()
                }
                .disabled(loading)
            }
        }
        .task {
            let tracked = store.trackedSelections(for: kind)
            selectedIDs = Set(tracked.map(\.item.id))
            leadMinutesByID = Dictionary(uniqueKeysWithValues:
                tracked.map { ($0.item.id, $0.leadMinutes) })
            candidates = await store.trackingCandidates(for: kind)
            loading = false
        }
    }

    private var filteredCandidates: [SelectionItem] {
        guard !search.isEmpty else { return candidates }
        return candidates.filter {
            $0.title.localizedCaseInsensitiveContains(search)
                || $0.subtitle.localizedCaseInsensitiveContains(search)
        }
    }
}

private struct WatchDayHeader: View {
    let day: ScheduleDay

    var body: some View {
        HStack {
            Text("\(shortWeekday), \(formattedDate)")
                .foregroundStyle(Color.brand)
            Spacer()
            Text("Н\(day.weekNumber)")
                .foregroundStyle(.secondary)
        }
        .font(.caption2.weight(.semibold))
        .textCase(nil)
    }

    private var shortWeekday: String {
        String(day.weekday.prefix(2)).capitalized
    }

    private var formattedDate: String {
        let source = DateFormatter()
        source.locale = Locale(identifier: "en_US_POSIX")
        source.dateFormat = "yyyy-MM-dd"
        guard let date = source.date(from: day.date) else { return day.date }
        let result = DateFormatter()
        result.locale = Locale(identifier: "ru_RU")
        result.dateFormat = "d MMM"
        return result.string(from: date)
    }
}

private struct WatchLessonRow: View {
    let lesson: Lesson
    let kind: ScheduleKind

    var body: some View {
        HStack(alignment: .top, spacing: 7) {
            Text(lesson.number.isEmpty ? "—" : lesson.number)
                .font(.caption.weight(.bold))
                .foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(Color.brandHeader, in: RoundedRectangle(cornerRadius: 8))

            VStack(alignment: .leading, spacing: 2) {
                Text(lesson.discipline)
                    .font(.caption.weight(.semibold))
                    .lineLimit(3)
                Text([lesson.time, lesson.format].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                if let peopleLine, !peopleLine.isEmpty {
                    Text(peopleLine)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                if kind != .auditorium, let room = lesson.auditorium, !room.isEmpty {
                    Label("Ауд. \(room)", systemImage: "door.left.hand.open")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
                if lesson.isSpecial {
                    Label("Особое объявление", systemImage: "star.fill")
                        .font(.caption2)
                        .foregroundStyle(.orange)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var peopleLine: String? {
        let groups = lesson.groups?.filter { !$0.isEmpty }.joined(separator: ", ") ?? ""
        switch kind {
        case .group:
            let value = [lesson.teacher ?? "", lesson.teacherTitle ?? ""]
                .filter { !$0.isEmpty }.joined(separator: ", ")
            return value.isEmpty ? nil : value
        case .teacher:
            return groups.isEmpty ? nil : groups
        case .auditorium:
            let value = [lesson.teacher ?? "", groups]
                .filter { !$0.isEmpty }.joined(separator: " · ")
            return value.isEmpty ? nil : value
        }
    }
}

private func icon(_ kind: ScheduleKind) -> String {
    switch kind {
    case .group: "person.3.fill"
    case .teacher: "person.fill"
    case .auditorium: "door.left.hand.open"
    }
}
