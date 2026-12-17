import SwiftUI

struct HomeView: View {
    @StateObject private var health = HealthStore()
    @AppStorage("goal") private var goal = 5000
    @AppStorage("km") private var km = false
    @State private var syncing = false
    @State private var msg: String?

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                header
                ZStack {
                    Circle().stroke(Color(white: 0.88), lineWidth: 16)
                    Circle()
                        .trim(from: 0, to: min(Double(health.today) / Double(goal), 1))
                        .stroke(Theme.yellow, style: StrokeStyle(lineWidth: 16, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    VStack {
                        Text("\(health.today)").font(.system(size: 54, weight: .bold))
                        Text("of \(goal)").foregroundStyle(.secondary)
                    }
                }
                .frame(width: 250, height: 250)
                Text(distance).font(.headline)
                Button {
                    Task { syncing = true; await health.refresh(); try? await API.sync(steps: health.today); syncing = false }
                } label: {
                    Text(syncing ? "Syncing…" : "Sync now").frame(maxWidth: .infinity).padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent).tint(Theme.red).padding(.horizontal)
                if let msg { Text(msg).font(.caption).foregroundStyle(.secondary) }
            }
            .padding(.vertical)
        }
        .background(Theme.bg)
        .task { await health.authorize() }
    }

    private var distance: String {
        km ? String(format: "%.2f km", Double(health.today) * 0.000762) : String(format: "%.2f mi", Double(health.today) * 0.000473)
    }
    private var header: some View {
        HStack {
            Text("Walker pro").font(.title2.bold())
            Spacer()
            Text("Sign in").foregroundStyle(Theme.yellow)
        }.padding(.horizontal)
    }
}

struct StatsView: View {
    @StateObject private var health = HealthStore()
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Stats").font(.largeTitle.bold())
                Text("Last 7 days").font(.headline)
                HStack(alignment: .bottom, spacing: 8) {
                    ForEach(Array(health.week.enumerated()), id: \.offset) { _, v in
                        let maxV = max(health.week.max() ?? 1, 1)
                        VStack {
                            RoundedRectangle(cornerRadius: 4)
                                .fill(v >= 5000 ? Theme.yellow : Color(white: 0.85))
                                .frame(width: 22, height: max(6, CGFloat(v) / CGFloat(maxV) * 120))
                            Text("\(v)").font(.system(size: 9)).foregroundStyle(.secondary)
                        }
                    }
                }.frame(maxWidth: .infinity)
                Text("Total \(health.week.reduce(0,+)) steps").font(.subheadline)
            }.padding()
        }.background(Theme.bg).task { await health.authorize() }
    }
}

struct ChatsView: View {
    @State private var groups: [Group] = []
    @State private var open: Group?
    @State private var messages: [Message] = []
    @State private var draft = ""

    var body: some View {
        NavigationStack {
            List(groups) { g in
                Button { open = g } label: {
                    VStack(alignment: .leading) {
                        Text(g.name).font(.headline)
                        Text("\(g.members) members").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle("Chats")
            .task { groups = (try? await API.groups()) ?? [] }
            .sheet(item: $open) { g in
                VStack {
                    List(messages) { m in
                        HStack {
                            if m.installation_id == API.installationId { Spacer() }
                            Text(m.body).padding(8)
                                .background(m.installation_id == API.installationId ? Theme.yellow : Color.white)
                                .clipShape(RoundedRectangle(cornerRadius: 12))
                            if m.installation_id != API.installationId { Spacer() }
                        }
                    }
                    HStack {
                        TextField("Message", text: $draft).textFieldStyle(.roundedBorder)
                        Button("Send") {
                            let text = draft; draft = ""
                            Task {
                                try? await API.send(g.id, text)
                                messages = (try? await API.messages(g.id)) ?? []
                            }
                        }.tint(Theme.red)
                    }.padding()
                }
                .task { messages = (try? await API.messages(g.id)) ?? [] }
            }
        }
    }
}

struct AlertsView: View {
    @State private var items: [Alert] = []
    var body: some View {
        NavigationStack {
            List(items) { a in
                HStack { Image(systemName: "star.fill").foregroundStyle(Theme.red); Text(a.text) }
            }
            .navigationTitle("Notifications")
            .task { items = (try? await API.alerts()) ?? [] }
        }
    }
}

struct SettingsView: View {
    @AppStorage("goal") private var goal = 5000
    @AppStorage("km") private var km = false
    @State private var wallet: Wallet?
    var body: some View {
        NavigationStack {
            Form {
                Section("Tracking") {
                    Stepper("Daily goal: \(goal)", value: $goal, in: 1000...30000, step: 500)
                    Toggle("Distance in km", isOn: $km)
                }
                Section("Wallet") {
                    if let w = wallet {
                        Text("\(w.balance) points · \(w.todaySteps) steps today")
                    } else { Text("Loading…") }
                }
                Section("Account") {
                    Text("ID \(API.installationId.prefix(12))…").font(.caption)
                }
                Section("About") {
                    Text("Walker pro for iOS 1.0").font(.caption)
                }
            }
            .navigationTitle("Settings")
            .task { wallet = try? await API.wallet() }
        }
    }
}
