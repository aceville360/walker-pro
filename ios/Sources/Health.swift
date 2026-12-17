import Foundation
import HealthKit

@MainActor
final class HealthStore: ObservableObject {
    @Published var today: Int = 0
    @Published var week: [Int] = Array(repeating: 0, count: 7)
    private let store = HKHealthStore()

    func authorize() async {
        guard HKHealthStore.isHealthDataAvailable() else { return }
        let type = HKQuantityType.quantityType(forIdentifier: .stepCount)!
        try? await store.requestAuthorization(toShare: [], read: [type])
        await refresh()
    }

    func refresh() async {
        let type = HKQuantityType.quantityType(forIdentifier: .stepCount)!
        let cal = Calendar.current
        let start = cal.startOfDay(for: Date())
        let pred = HKQuery.predicateForSamples(withStart: start, end: Date())
        today = await sum(type, pred)

        var values: [Int] = []
        for i in (0..<7).reversed() {
            let day = cal.date(byAdding: .day, value: -i, to: start)!
            let end = cal.date(byAdding: .day, value: 1, to: day)!
            let p = HKQuery.predicateForSamples(withStart: day, end: end)
            values.append(await sum(type, p))
        }
        week = values
    }

    private func sum(_ type: HKQuantityType, _ predicate: NSPredicate) async -> Int {
        await withCheckedContinuation { cont in
            let q = HKStatisticsQuery(quantityType: type, quantitySamplePredicate: predicate, options: .cumulativeSum) { _, stats, _ in
                let v = stats?.sumQuantity()?.doubleValue(for: .count()) ?? 0
                cont.resume(returning: Int(v))
            }
            store.execute(q)
        }
    }
}
