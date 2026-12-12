import Foundation

actor APIClient {
    static let shared = APIClient()
    static let baseURL = URL(string: "http://tfcsu.ru:8100/")!

    private let session: URLSession
    private let decoder = JSONDecoder()

    init() {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 20
        configuration.timeoutIntervalForResource = 30
        #if os(watchOS)
        let userAgent = "TFCSUSchedule-watchOS/2.3"
        #else
        let userAgent = "TFCSUSchedule-iOS/2.3"
        #endif
        configuration.httpAdditionalHeaders = [
            "Accept": "application/json",
            "User-Agent": userAgent
        ]
        session = URLSession(configuration: configuration)
    }

    func targets(for kind: ScheduleKind) async throws -> (items: [SelectionItem], data: Data) {
        let data = try await request(path: kind.listPath)
        return (try Self.decodeTargets(kind: kind, data: data), data)
    }

    func schedule(kind: ScheduleKind, id: Int, from: String, to: String)
        async throws -> (schedule: ScheduleEnvelope, data: Data) {
        var components = URLComponents(url: Self.baseURL.appendingPathComponent(kind.schedulePath),
                                       resolvingAgainstBaseURL: false)!
        components.queryItems = [
            URLQueryItem(name: kind.identifierParameter, value: String(id)),
            URLQueryItem(name: "date_from", value: from),
            URLQueryItem(name: "date_to", value: to)
        ]
        let data = try await request(url: components.url!)
        return (try decoder.decode(ScheduleEnvelope.self, from: data), data)
    }

    nonisolated static func decodeTargets(kind: ScheduleKind, data: Data) throws -> [SelectionItem] {
        let decoder = JSONDecoder()
        let values: [SelectionItem]
        switch kind {
        case .group:
            values = try decoder.decode(GroupListEnvelope.self, from: data).groups.map(\.selection)
        case .teacher:
            values = try decoder.decode(TeacherListEnvelope.self, from: data).teachers.map(\.selection)
        case .auditorium:
            values = try decoder.decode(AuditoriumListEnvelope.self, from: data).auditoriums.map(\.selection)
        }
        if values.isEmpty { throw ScheduleError.emptyList }
        return values
    }

    nonisolated static func decodeSchedule(data: Data) throws -> ScheduleEnvelope {
        try JSONDecoder().decode(ScheduleEnvelope.self, from: data)
    }

    private func request(path: String) async throws -> Data {
        try await request(url: Self.baseURL.appendingPathComponent(path))
    }

    private func request(url: URL) async throws -> Data {
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw ScheduleError.invalidResponse
        }
        guard 200 ..< 300 ~= http.statusCode else {
            let detail = try? decoder.decode(APIErrorEnvelope.self, from: data).error
            throw ScheduleError.server(detail ?? "Сервер вернул код \(http.statusCode)")
        }
        return data
    }
}
