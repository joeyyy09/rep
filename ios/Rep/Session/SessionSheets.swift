import RepCore
import SwiftUI

/// Tap a weight or reps: big numbers and − / + by the machine's step. No keyboard.
struct SetSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    var sid: Int, item: SessionItem, idx: Int
    var body: some View {
        let e = item.e
        ScrollView {
            if let s = item.se.log.first(where: { $0.idx == idx }) {
                VStack(spacing: 16) {
                    Text("Set \(idx + 1) · \(e.shortName)").repFont(.heading).frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
                    if e.loadType != .bodyweight {
                        stepper(e.perSide || e.loadType == .plates ? "Weight (kg per side)" : "Weight (kg)", fmtKg(s.kg), { change { $0.kg = max(0, $0.kg - e.step) } }, { change { $0.kg += e.step } })
                        if e.loadType == .plates { Text(plateLine(s.kg, smallestPlate: app.settings.smallestPlate, sledKg: app.settings.sledKg)).repFont(.small).foregroundStyle(RepColor.muted) }
                    }
                    stepper("Reps", "\(s.reps)", { change { $0.reps = max(0, $0.reps - 1) } }, { change { $0.reps += 1 } })
                    PrimaryButton("Done") { dismiss() }
                }
                .padding(24)
            }
        }
        .presentationDetents([.medium, .large]).sheetStyle()
    }
    private func change(_ f: (inout SetLog) -> Void) { app.save { try $0.updateSet(sid, item.id, idx: idx, f) } }
    private func stepper(_ label: String, _ value: String, _ minus: @escaping () -> Void, _ plus: @escaping () -> Void) -> some View {
        VStack(spacing: 4) {
            Text(label).repFont(.small).foregroundStyle(RepColor.muted)
            HStack {
                StepButton(plus: false, label: "Less, \(label)", outlined: true, action: minus)
                Text(value).repFont(.bigNumber).lineLimit(1).minimumScaleFactor(0.5).frame(maxWidth: 170)
                StepButton(plus: true, label: "More, \(label)", outlined: true, action: plus)
            }
        }
    }
}

/// Machine taken or Hurts: up to three machines for the same muscles.
struct SwapSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    var sid: Int, item: SessionItem
    @State var hurts: Bool
    @State private var pick = 0

    var body: some View {
        let alts = Array(item.e.swaps.compactMap(app.repo.exercise).filter(\.available).prefix(3))
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Same muscles: \(item.e.muscles.lowercased())").repFont(.body).foregroundStyle(RepColor.muted)
                    Picker("Reason", selection: $hurts) { Text("Machine taken").tag(false); Text("Hurts (joint)").tag(true) }.pickerStyle(.segmented)
                    if alts.isEmpty { Text("No other machine for these muscles is marked as available.").repFont(.body).foregroundStyle(RepColor.muted) }
                    ForEach(Array(alts.enumerated()), id: \.element.id) { i, a in
                        Button { pick = i } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) { Text(a.name).repFont(.bodyStrong); Text(a.muscles).repFont(.small).foregroundStyle(RepColor.muted) }
                                    .multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
                                VStack(alignment: .trailing, spacing: 2) { Text(weightText(a, a.startKg)).repFont(.number); Text("start").repFont(.small).foregroundStyle(RepColor.muted) }
                            }
                            .padding(16).card(18, border: i == pick ? RepColor.ember : .clear, fill: RepColor.surface3)
                        }
                        .buttonStyle(.plain).accessibilityAddTraits(i == pick ? .isSelected : [])
                    }
                    if hurts {
                        Text("\(item.e.shortName) gets a pain flag: no weight increases until you clear it in Plan. It never clears by itself.").repFont(.small).foregroundStyle(RepColor.emberText)
                    } else {
                        Button("Or come back to \(item.e.shortName.lowercased()) after the next exercise.") { app.save { try $0.postpone(sid, item.id) }; dismiss() }
                            .repFont(.body).foregroundStyle(RepColor.muted).multilineTextAlignment(.leading).buttonStyle(.roomy)
                    }
                    HStack(spacing: 12) {
                        PrimaryButton("Just today") { swap(alts[pick], inPlan: false) }
                        OutlineButton("Replace in plan") { swap(alts[pick], inPlan: true) }
                    }
                    .disabled(alts.isEmpty)
                }
                .padding(20)
            }
            .navigationTitle("Swap \(item.e.shortName.lowercased())").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .sheetStyle()
    }
    private func swap(_ e: Exercise, inPlan: Bool) {
        app.save { try $0.swap(sid, item.id, to: e.id, replaceInPlan: inPlan, pain: hurts) }
        dismiss()
    }
}

struct HowToSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    var item: SessionItem
    var replaceVideo: () -> Void
    @State private var setting = ""

    var body: some View {
        let e = item.e
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    Text(e.muscles).repFont(.body).foregroundStyle(RepColor.muted)
                    head("Set up the machine")
                    Text(e.setup).repFont(.body).foregroundStyle(RepColor.ink2)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("My setting").repFont(.small).foregroundStyle(RepColor.muted)
                        TextField("Seat 4, handles at chest height", text: $setting).repFont(.bodyStrong).submitLabel(.done).onSubmit(save)
                    }
                    .padding(14).card(16, fill: RepColor.surface3)
                    head("Do the rep")
                    ForEach(Array(e.steps.enumerated()), id: \.offset) { i, s in line("\(i + 1)", s) }
                    head("Feel it in")
                    Text(e.feel).repFont(.body)
                    head("Breathing")
                    Text(e.breathing).repFont(.body)
                    head("Common mistakes")
                    ForEach(e.mistakes, id: \.self) { line("•", $0) }
                    OutlineButton("Replace video", action: replaceVideo).padding(.top, 12)
                }
                .padding(20)
            }
            .navigationTitle(e.name).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .sheetStyle()
        .onAppear { setting = item.setting }
        .onDisappear(perform: save)
    }
    private func save() {
        let t = setting.trimmingCharacters(in: .whitespacesAndNewlines)
        if t != app.repo.data.machineSettings[item.e.id] ?? "" { app.save { try $0.setMachineSetting(item.e.id, t) } }
    }
    private func head(_ t: String) -> some View { Text(t).repFont(.heading).padding(.top, 12).accessibilityAddTraits(.isHeader) }
    private func line(_ lead: String, _ t: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Text(lead).repFont(.bodyStrong).foregroundStyle(RepColor.ember)
            Text(t).repFont(.body).foregroundStyle(RepColor.ink2)
        }
        .accessibilityElement(children: .combine)
    }
}

struct ReplaceVideoSheet: View {
    @Environment(\.dismiss) private var dismiss
    var save: (String) -> Void
    @State private var text = ""
    var body: some View {
        NavigationStack {
            Form {
                Section { TextField("https://youtu.be/…", text: $text).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled() } footer: { Text("Paste a YouTube link.") }
            }
            .scrollContentBackground(.hidden).navigationTitle("Replace video").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Use") { if let id = parseYouTubeId(text) { save(id) }; dismiss() }.disabled(parseYouTubeId(text) == nil) }
            }
        }
        .presentationDetents([.medium]).sheetStyle()
    }
}

/// Trim the loop to the demo part of the video.
struct LoopSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State var start: Int
    @State var end: Int
    var now: Int
    var save: (Int, Int) -> Void
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    Text("The video is at \(mmss(now)).").repFont(.small).foregroundStyle(RepColor.muted)
                    StepperRow(name: "Start", value: mmss(start), minus: { start = max(0, start - 1) }, plus: { start += 1 })
                    Button("Start at \(mmss(now))") { start = now }.buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.ember)
                    StepperRow(name: "End", value: end <= 0 ? "end" : mmss(end), minus: { end = max(0, end - 1) }, plus: { end += 1 })
                    Button("End at \(mmss(now))") { end = now }.buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.ember)
                    OutlineButton("Whole video") { start = 0; end = 0 }.padding(.top, 8)
                }
                .padding(20)
            }
            .navigationTitle("Loop the demo part").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { save(start, end); dismiss() }.disabled(end != 0 && end <= start) }
            }
        }
        .presentationDetents([.medium, .large]).sheetStyle()
    }
}
