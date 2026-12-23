import HealthKit
import Observation
import RepCore

struct HealthToday { var day: RepCore.Day, steps: Int?, sleep: TimeInterval?, resting: Int? }

struct HealthTrends {
    var today: RepCore.Day
    var steps: [DayValue], sleep: [DayValue], resting: [DayValue], weight: [DayValue]
}

/// Everything the screens know about Apple Health. Reads only after Connect and only while a screen is open. Values stay
/// in memory: they are never stored or logged. A failed read counts as no data, so health can't get in the way of training.
///
/// HealthKit never says whether reading was refused; it just returns nothing. So "no data" is worded as either.
@MainActor @Observable
final class HealthModel {
    private(set) var today: HealthToday?
    private(set) var trends: HealthTrends?
    private(set) var latestWeight: Reading?
    let available = HKHealthStore.isHealthDataAvailable()

    @ObservationIgnored private let store = HKHealthStore()
    @ObservationIgnored private var sending = false
    @ObservationIgnored unowned let repo: Repo

    init(repo: Repo) { self.repo = repo }

    private static let steps = HKQuantityType(.stepCount), heart = HKQuantityType(.heartRate), resting = HKQuantityType(.restingHeartRate)
    private static let weight = HKQuantityType(.bodyMass), sleep = HKCategoryType(.sleepAnalysis), workout = HKObjectType.workoutType()
    private static let bpm = HKUnit.count().unitDivided(by: .minute())

    var connected: Bool { available && repo.settings.healthConnected }

    // MARK: Connecting

    func connect() async throws {
        try await store.requestAuthorization(toShare: [], read: [Self.steps, Self.heart, Self.resting, Self.weight, Self.sleep])
        try repo.updateSettings { $0.healthConnected = true }
        await refreshToday()
        await refreshTrends()
    }

    /// Stops reading and saving. An app can't take back its own access; Settings explains how the user can.
    func disconnect() throws {
        try repo.updateSettings { $0.healthConnected = false; $0.healthSendSince = nil; $0.healthRowDismissed = true }
        today = nil; trends = nil; latestWeight = nil
    }

    // MARK: Reading

    func refreshToday() async {
        guard connected else { return }
        let day = repo.today
        async let steps = dailySteps([day])
        async let sleep = sleepSamples(HealthMath.nightRange(day))
        async let resting = readings(Self.resting, Self.bpm, days: 7)
        let t = HealthToday(day: day, steps: await steps.first?.value.map { Int($0) }, sleep: HealthMath.nightSleep(day, await sleep),
                            resting: HealthMath.latest(await resting).map { Int($0.value.rounded()) })
        if connected { today = t }
    }

    func refreshTrends() async {
        guard connected else { return }
        let day = repo.today, week = HealthMath.lastDays(day, 7)
        async let steps = dailySteps(week)
        async let sleep = sleepSamples(DateInterval(start: HealthMath.nightRange(week[0]).start, end: HealthMath.nightRange(day).end))
        async let resting = readings(Self.resting, Self.bpm, days: 7)
        async let weight = readings(Self.weight, .gramUnit(with: .kilo), days: 30)
        let nights = await sleep, weights = await weight
        let t = HealthTrends(
            today: day, steps: await steps,
            sleep: week.map { d in DayValue(day: d, value: HealthMath.nightSleep(d, nights).map { $0 / 3600 }) },
            resting: HealthMath.dailyAverage(week, await resting), weight: HealthMath.dailyLast(HealthMath.lastDays(day, 30), weights))
        if connected { trends = t; latestWeight = HealthMath.latest(weights) }
    }

    /// A newer bodyweight than the one in Settings, to offer.
    var weightOffer: Reading? {
        guard connected else { return nil }
        return HealthMath.weightOffer(settingsKg: repo.settings.bodyweight, settingsAt: repo.settings.bodyweightAt, latest: latestWeight)
    }

    /// Average and peak over a finished session; nil until a watch has synced, or if heart rate isn't allowed.
    func sessionHeart(_ s: Session) async -> HeartStats? {
        guard connected, let end = s.endedAt, end > s.startedAt else { return nil }
        let q = HKStatisticsQueryDescriptor(predicate: .quantitySample(type: Self.heart, predicate: Self.between(s.startedAt, end)),
                                            options: [.discreteAverage, .discreteMax])
        guard let r = try? await q.result(for: store), let avg = r.averageQuantity(), let peak = r.maximumQuantity() else { return nil }
        return HeartStats(average: Int(avg.doubleValue(for: Self.bpm).rounded()), peak: Int(peak.doubleValue(for: Self.bpm).rounded()))
    }

    private static func between(_ a: Date, _ b: Date) -> NSPredicate { HKQuery.predicateForSamples(withStart: a, end: b, options: .strictStartDate) }

    /// Totals from a statistics query, which merges phone and watch instead of counting the same steps twice.
    private func dailySteps(_ days: [RepCore.Day]) async -> [DayValue] {
        let range = DateInterval(start: days.first!.start(), end: days.last!.adding(1).start())
        // No strict option: steps recorded across midnight are split between the two days.
        let q = HKStatisticsCollectionQueryDescriptor(
            predicate: .quantitySample(type: Self.steps, predicate: HKQuery.predicateForSamples(withStart: range.start, end: range.end)),
            options: .cumulativeSum, anchorDate: range.start, intervalComponents: DateComponents(day: 1))
        let r = try? await q.result(for: store)
        return days.map { d in DayValue(day: d, value: r?.statistics(for: d.start())?.sumQuantity()?.doubleValue(for: .count())) }
    }

    private func readings(_ type: HKQuantityType, _ unit: HKUnit, days: Int) async -> [Reading] {
        let day = repo.today
        let q = HKSampleQueryDescriptor(
            predicates: [.quantitySample(type: type, predicate: Self.between(day.adding(1 - days).start(), day.adding(1).start()))],
            sortDescriptors: [SortDescriptor(\.startDate)])
        return ((try? await q.result(for: store)) ?? []).map { Reading(at: $0.startDate, value: $0.quantity.doubleValue(for: unit)) }
    }

    private func sleepSamples(_ range: DateInterval) async -> [SleepSample] {
        let q = HKSampleQueryDescriptor(
            predicates: [.categorySample(type: Self.sleep, predicate: HKQuery.predicateForSamples(withStart: range.start, end: range.end))],
            sortDescriptors: [SortDescriptor(\.startDate)])
        return ((try? await q.result(for: store)) ?? []).compactMap { s in
            let kind: SleepSample.Kind
            switch HKCategoryValueSleepAnalysis(rawValue: s.value) {
            case .asleepUnspecified: kind = .asleep
            case .asleepCore, .asleepDeep, .asleepREM: kind = .stage
            case .awake: kind = .awake
            default: return nil // in bed isn't asleep
            }
            return SleepSample(start: s.startDate, end: s.endDate, kind: kind, source: s.sourceRevision.source.bundleIdentifier)
        }
    }

    // MARK: Saving workouts

    /// Returns false if Health doesn't allow it.
    func setSendWorkouts(_ on: Bool) async throws -> Bool {
        if on {
            try await store.requestAuthorization(toShare: [Self.workout], read: [])
            guard store.authorizationStatus(for: Self.workout) == .sharingAuthorized else { return false }
        }
        try repo.updateSettings { $0.healthSendSince = on ? .now : nil }
        return true
    }

    /// Saves sessions finished since the toggle was turned on. Safe to call any time: each is looked up by its id first,
    /// and the sync identifier makes Health drop a copy if one still gets through.
    func sendWorkouts() async {
        guard connected, !sending, store.authorizationStatus(for: Self.workout) == .sharingAuthorized else { return }
        sending = true
        defer { sending = false }
        for s in HealthMath.unsent(repo.data) {
            do {
                let id = HealthMath.workoutId(s)
                let q = HKSampleQueryDescriptor(
                    predicates: [.workout(HKQuery.predicateForObjects(withMetadataKey: HKMetadataKeySyncIdentifier, allowedValues: [id]))], sortDescriptors: [], limit: 1)
                if try await q.result(for: store).isEmpty {
                    guard repo.settings.healthSendSince != nil else { return }
                    let c = HKWorkoutConfiguration()
                    c.activityType = .traditionalStrengthTraining
                    c.locationType = .indoor
                    let b = HKWorkoutBuilder(healthStore: store, configuration: c, device: .local())
                    try await b.beginCollection(at: s.startedAt)
                    try await b.addMetadata([HKMetadataKeySyncIdentifier: id, HKMetadataKeySyncVersion: 1,
                                             HKMetadataKeyWorkoutBrandName: repo.data.planDays[s.planDayId]?.name ?? "Rep"])
                    try await b.endCollection(at: s.endedAt!)
                    _ = try await b.finishWorkout()
                }
                try repo.markSentToHealth(s.id)
            } catch {
                return // Health is locked or busy. Tried again next time Rep opens.
            }
        }
    }
}
