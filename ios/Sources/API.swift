import Foundation

struct Message: Codable, Identifiable {
    let id: String; let group_id: String; let installation_id: String
    let body: String; let created_at: Int64
    let reply_to: String?; let gif: String?; let reactions: String?
}
struct MessagesResponse: Codable { let items: [Message] }
struct Group: Codable, Identifiable { let id: String; let name: String; let goal: Int; let members: Int }
struct GroupsResponse: Codable { let items: [Group] }
struct Alert: Codable, Identifiable { let id: String; let kind: String; let text: String; let seen: Int }
struct AlertsResponse: Codable { let items: [Alert] }
struct Wallet: Codable { let balance: Int; let todaySteps: Int; let streak: Int }

enum API {
    // Simulator reaches the Mac host on 127.0.0.1; dev server runs HTTP on 8788.
    static let base = URL(string: "http://127.0.0.1:8788/")!

    static var installationId: String {
        if let v = UserDefaults.standard.string(forKey: "installationId") { return v }
        let v = UUID().uuidString
        UserDefaults.standard.set(v, forKey: "installationId")
        return v
    }
    static var token: String? {
        get { UserDefaults.standard.string(forKey: "token") }
        set { UserDefaults.standard.set(newValue, forKey: "token") }
    }

    static func call<T: Decodable>(_ path: String, method: String = "GET", body: [String: Any]? = nil) async throws -> T {
        if token == nil { try await register() }
        var req = URLRequest(url: base.appendingPathComponent(path))
        req.httpMethod = method
        req.setValue("Bearer \(token ?? "")", forHTTPHeaderField: "Authorization")
        if let body {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let (data, resp) = try await URLSession.shared.data(for: req)
        if let http = resp as? HTTPURLResponse, http.statusCode == 401 {
            token = nil; try await register()
            return try await call(path, method: method, body: body)
        }
        return try JSONDecoder().decode(T.self, from: data)
    }

    static func register() async throws {
        var req = URLRequest(url: base.appendingPathComponent("v1/register"))
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: ["installationId": installationId, "platform": "ios"])
        let (data, _) = try await URLSession.shared.data(for: req)
        struct T: Codable { let token: String }
        token = try JSONDecoder().decode(T.self, from: data).token
    }

    static func groups() async throws -> [Group] {
        let r: GroupsResponse = try await call("v1/groups"); return r.items
    }
    static func messages(_ g: String) async throws -> [Message] {
        let r: MessagesResponse = try await call("v1/messages?groupId=\(g)"); return r.items
    }
    static func send(_ g: String, _ text: String) async throws {
        struct R: Codable { let id: String }
        let _: R = try await call("v1/messages", method: "POST", body: ["groupId": g, "body": text])
    }
    static func alerts() async throws -> [Alert] {
        let r: AlertsResponse = try await call("v1/alerts"); return r.items
    }
    static func wallet() async throws -> Wallet { try await call("v1/wallet") }

    static func sync(steps: Int) async throws {
        struct Ingest: Codable { let credited: Int; let steps: Int }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let formatter = DateFormatter(); formatter.dateFormat = "yyyy-MM-dd"
        let _: Ingest = try await call("v1/steps", method: "POST", body: [
            "localDate": formatter.string(from: Date()),
            "records": [[
                "startTime": now - 3_600_000, "endTime": now,
                "startTimeZone": TimeZone.current.identifier,
                "stepCount": steps, "origin": "com.apple.health", "method": 1
            ]]
        ])
    }
}
