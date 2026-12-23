import RepCore
import SwiftUI

private struct DayChips: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        HStack(spacing: 0) {
            ForEach(1...7, id: \.self) { d in
                let on = app.settings.trainingDays.contains(d)
                Button { app.set { if on { $0.trainingDays.remove(d) } else { $0.trainingDays.insert(d) } } } label: {
                    Text(DayNames.letters[d - 1]).repFont(.bodyStrong).foregroundStyle(on ? RepColor.ink : RepColor.muted)
                        .frame(width: 40, height: 40).background(on ? RepColor.emberSoft : .clear, in: .circle)
                        .overlay { Circle().strokeBorder(on ? RepColor.ember : RepColor.stroke, lineWidth: 1.5) }
                        .frame(maxWidth: .infinity, minHeight: 48).contentShape(.rect)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Train on \(DayNames.long(d))").accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }
}

private struct PermissionRows: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        row("Notifications", "Tells you when a rest ends while Rep isn't open", app.permissions.notifications) { Task { await app.permissions.fixNotifications() } }
        row("Live Activities", "The rest countdown on your lock screen", app.permissions.liveActivities) { app.permissions.openSettings() }
    }
    private func row(_ name: String, _ why: String, _ ok: Bool, fix: @escaping () -> Void) -> some View {
        SettingRow(name: name, sub: why) {
            if ok { Text("On").repFont(.bodyStrong).foregroundStyle(RepColor.rest) } else {
                Button("Fix", action: fix).repFont(.bodyStrong).buttonStyle(.roomy(padding: 16)).foregroundStyle(RepColor.ground)
                    .background(RepColor.ember, in: .rect(cornerRadius: 16))
                    .accessibilityLabel("Fix \(name)")
            }
        }
    }
}

private struct PlateRows: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        SettingRow(name: "Smallest plate", sub: "Plate-loaded machines") {}
        HStack(spacing: 8) {
            ForEach([1.25, 2.5, 5], id: \.self) { p in Chip(text: "\(fmtKg(p)) kg", on: app.settings.smallestPlate == p) { app.set { $0.smallestPlate = p } } }
        }
        StepperRow(name: "Sled weight", sub: "On the machine's sticker; 0 if unsure", value: "\(fmtKg(app.settings.sledKg)) kg",
                   minus: { app.set { $0.sledKg = max(0, $0.sledKg - 5) } }, plus: { app.set { $0.sledKg += 5 } })
        Toggle(isOn: Binding { app.settings.hasAddon } set: { v in app.set { $0.hasAddon = v } }) {
            SettingRow(name: "Own a 1.25–2.5 kg add-on weight", sub: "Small steps add it instead of widening the rep range") {}
        }
    }
}

private struct BodyRows: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        StepperRow(name: "Bodyweight", value: "\(fmtKg(app.settings.bodyweight)) kg",
                   minus: { app.set { $0.bodyweight = max(20, $0.bodyweight - 1) } }, plus: { app.set { $0.bodyweight += 1 } })
        WeightOffer()
        StepperRow(name: "Goal weight", value: "\(fmtKg(app.settings.goal)) kg",
                   minus: { app.set { $0.goal = max(20, $0.goal - 1) } }, plus: { app.set { $0.goal += 1 } })
    }
}

/// "Use 70.5 kg" when Apple Health has a newer bodyweight. Never applied by itself.
struct WeightOffer: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        if let r = app.health.weightOffer {
            Button { app.save { try $0.useWeight(r) } } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Use \(fmtKg(r.value)) kg").repFont(.bodyStrong).foregroundStyle(RepColor.ember)
                    Text("From Apple Health, \(r.at.formatted(date: .abbreviated, time: .shortened)). Settings has \(fmtKg(app.settings.bodyweight)) kg.")
                        .repFont(.small).foregroundStyle(RepColor.muted).multilineTextAlignment(.leading)
                }
                .padding(12).card(12, border: RepColor.ember, fill: RepColor.emberSoft)
            }
            .buttonStyle(.plain)
        }
    }
}

struct SettingsView: View {
    @Environment(AppModel.self) private var app
    @State private var importing = false

    var body: some View {
        let s = app.settings
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                group("Permissions") { PermissionRows() }
                group("Training") {
                    StepperRow(name: "Gym starts", sub: "Session end estimates follow it", value: TimeModel.endText(s.gymStartMin, 0),
                               minus: { app.set { $0.gymStartMin = ($0.gymStartMin + 1410) % 1440 } }, plus: { app.set { $0.gymStartMin = ($0.gymStartMin + 30) % 1440 } })
                    DayChips()
                    SettingRow(name: "Rest-end alert", sub: "With Rep open, sound plays only through headphones. With Rep closed it's a notification: it follows your ring/silent switch and Focus.") {}
                    HStack(spacing: 8) {
                        Chip(text: "Vibrate", on: !s.alertSound) { app.set { $0.alertSound = false } }
                        Chip(text: "Vibrate + sound", on: s.alertSound) { app.set { $0.alertSound = true } }
                    }
                    Toggle(isOn: Binding { s.videoOnData } set: { v in app.set { $0.videoOnData = v } }) {
                        SettingRow(name: "Videos on mobile data", sub: s.videoOnData ? "On" : "Off: setup steps only") {}
                    }
                }
                group("Machines") {
                    PlateRows()
                    SettingRow(name: "Increments", sub: "Stacks and cables 2.5 kg · plates 5 kg/side · from the exercise library") {}
                }
                group("Body") {
                    BodyRows()
                    SettingRow(name: "Meal plan", sub: app.mealPlan.map { "\($0.name) · \(grouped($0.kcalTarget)) kcal · \($0.proteinTarget) g protein a day" } ?? "None loaded: pick your meal-plan.json") {
                        Button(app.mealPlan == nil ? "Load" : "Replace") { importing = true }.buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.ember)
                    }
                }
                group("Apple Health") { HealthRows() }
            }
            .page()
        }
        .background(RepColor.ground).navigationTitle("Settings").navigationBarTitleDisplayMode(.inline)
        .jsonImporter(isPresented: $importing, app: app)
        .task { await app.permissions.refresh(); await app.health.refreshTrends() }
    }

    private func group(_ title: String, @ViewBuilder _ content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionLabel(title)
            VStack(alignment: .leading, spacing: 4) { content() }.padding(.horizontal, 16).padding(.vertical, 8).card(18)
        }
    }
}

private struct HealthRows: View {
    @Environment(AppModel.self) private var app
    @State private var busy = false
    @State private var refused = false
    @State private var confirm = false

    var body: some View {
        if !app.health.available {
            SettingRow(name: "Not available", sub: "This device has no Apple Health.") {}
        } else if !app.health.connected {
            SettingRow(name: "Not connected", sub: "Rep can show your steps, sleep, heart rate and bodyweight. They stay on your phone.") {
                Button("Connect") { run { try await app.health.connect() } }.buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.ember).disabled(busy)
            }
        } else {
            SettingRow(name: "Connected", sub: "Apple doesn't tell apps what you allowed, so anything you turned off just shows as no data.") {}
            SettingRow(name: "Change what Rep can read", sub: "In the Health app: your picture › Apps › Rep.") {}
            Toggle(isOn: Binding { app.settings.healthSendSince != nil } set: { on in run { refused = !(try await app.health.setSendWorkouts(on)) } }) {
                SettingRow(name: "Save finished workouts to Health", sub: "Start, end and type only, from the next session on") {}
            }
            .disabled(busy)
            if refused {
                Text("Health isn't letting Rep save workouts. Allow it in the Health app under your picture › Apps › Rep, then turn this on again.")
                    .repFont(.small).foregroundStyle(RepColor.emberText)
            }
            Button("Disconnect") { confirm = true }.buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.danger)
                .confirmationDialog("Disconnect Apple Health?", isPresented: $confirm, titleVisibility: .visible) {
                    Button("Disconnect", role: .destructive) { run { try app.health.disconnect() } }
                } message: {
                    Text("Rep stops reading and saving. Workouts already saved stay in Health. To remove Rep's access as well, use the Health app.")
                }
        }
    }

    private func run(_ work: @escaping () async throws -> Void) {
        busy = true; refused = false
        Task { do { try await work() } catch { app.alert = error.localizedDescription }; busy = false }
    }
}

/// First launch, on one page: slot, machines, plates, you, permissions.
struct SetupView: View {
    @Environment(AppModel.self) private var app
    @State private var missing: Set<String> = []

    private static let groups: [(String, [String])] = [
        ("Chest", ["chest"]), ("Shoulders", ["shoulders", "sidedelt", "reardelt"]), ("Arms", ["triceps", "biceps"]),
        ("Back", ["lats", "midback"]), ("Legs", ["quads", "quadiso", "hams", "calves"]), ("Core", ["core", "lowerback"]),
    ]

    var body: some View {
        let s = app.settings
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("First launch · 5 short steps").repFont(.body).foregroundStyle(RepColor.muted).padding(.top, 24)
                Text("Set up Rep").repFont(.display).accessibilityAddTraits(.isHeader)

                step("STEP 1 · YOUR SLOT", "When do you train?")
                StepperRow(name: "Gym starts", sub: "End times are worked out from this.", value: TimeModel.endText(s.gymStartMin, 0),
                           minus: { app.set { $0.gymStartMin = ($0.gymStartMin + 1410) % 1440 } }, plus: { app.set { $0.gymStartMin = ($0.gymStartMin + 30) % 1440 } })
                    .padding(.horizontal, 16).card(18, border: RepColor.ember).padding(.bottom, 12)
                DayChips()
                Text("Tap a day to change it; also in Settings.").repFont(.small).foregroundStyle(RepColor.muted).padding(.top, 8)

                step("STEP 2 · YOUR GYM", "Which machines does it have?")
                Text("Untick anything missing. Rep swaps it for one that works the same muscle.").repFont(.body).foregroundStyle(RepColor.muted)
                ForEach(Self.groups, id: \.0) { name, muscles in
                    Text(name).repFont(.label).foregroundStyle(RepColor.muted).padding(.top, 14).padding(.bottom, 4).accessibilityAddTraits(.isHeader)
                    ForEach(app.repo.exercises.filter { muscles.contains($0.muscle) }) { machine($0) }
                }

                step("STEP 3 · WEIGHT STACKS", "Plate-loaded machines")
                Text("Stacks and cables count in kg with 2.5 kg steps. Leg press, hack squat and high row are per side.").repFont(.body).foregroundStyle(RepColor.muted)
                PlateRows()

                step("STEP 4 · YOU", "Where you are and where you're going")
                BodyRows()

                step("STEP 5 · PERMISSIONS", "So the rest timer works")
                PermissionRows()
            }
            .page()
        }
        .background(RepColor.ground)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            BottomBar {
                PrimaryButton("Finish setup") {
                    app.save { r in
                        try r.applyAvailability(missing: missing)
                        try r.updateSettings { $0.onboarded = true }
                    }
                }
            }
        }
    }

    private func step(_ kicker: String, _ title: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(kicker).repFont(.label).foregroundStyle(RepColor.ember)
            Text(title).repFont(.title).accessibilityAddTraits(.isHeader)
        }
        .padding(.top, 28).padding(.bottom, 10)
    }

    private func machine(_ e: Exercise) -> some View {
        let on = !missing.contains(e.id)
        let alt = e.swaps.first { !missing.contains($0) }.flatMap(app.repo.exercise)?.shortName
        return Button { if on { missing.insert(e.id) } else { missing.remove(e.id) } } label: {
            HStack(spacing: 14) {
                Image(systemName: on ? "checkmark.square.fill" : "square").font(.title2).foregroundStyle(on ? RepColor.ember : RepColor.stroke)
                VStack(alignment: .leading, spacing: 2) {
                    Text(e.name).repFont(.bodyStrong).foregroundStyle(RepColor.ink)
                    Text(on ? e.muscles : "Missing: plan uses \(alt ?? "nothing yet") instead").repFont(.small).foregroundStyle(on ? RepColor.muted : RepColor.emberText)
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            }
            .frame(minHeight: 56).contentShape(.rect)
        }
        .buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : [])
    }
}
