import RepCore
import SwiftUI

struct PlanView: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        let s = app.settings
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Plan").repFont(.display).accessibilityAddTraits(.isHeader)
                        Text("The week · tap a day to edit").repFont(.body).foregroundStyle(RepColor.muted)
                    }
                    Spacer()
                    let n = app.permissions.toFix
                    NavigationLink { SettingsView() } label: {
                        Image(systemName: "gearshape.fill").foregroundStyle(RepColor.ink).frame(width: 48, height: 48).background(RepColor.surface2, in: .circle)
                            .overlay(alignment: .topTrailing) {
                                if n > 0 { Text("\(n) to fix").repFont(.label).padding(.horizontal, 6).padding(.vertical, 2).background(RepColor.danger, in: .capsule).fixedSize().offset(x: 6, y: -8) }
                            }
                    }
                    .buttonStyle(.plain).accessibilityLabel(n > 0 ? "Settings, \(n) to fix" : "Settings")
                }
                .padding(.top, 16).padding(.bottom, 6)
                ForEach(app.repo.data.days) { d in
                    if d.kind == "rest" { row(d, s) } else {
                        NavigationLink { PlanDayView(dayId: d.id) } label: { row(d, s) }.buttonStyle(.plain)
                    }
                }
                Text("Full sets shown. Weeks 1–2 run 2 working sets per exercise.").repFont(.small).foregroundStyle(RepColor.muted)
            }
            .page()
        }
        .background(RepColor.ground).toolbar(.hidden, for: .navigationBar)
    }

    private func row(_ d: PlanDay, _ s: Settings) -> some View {
        let mins = app.repo.planMinutes(d.items)
        return HStack(spacing: 14) {
            Text(DayNames.letters[d.weekday - 1]).repFont(.bodyStrong).frame(width: 40, height: 40).overlay { Circle().strokeBorder(RepColor.kind(d.kind), lineWidth: 3) }.accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text("\(DayNames.short(d.weekday)) · \(d.name)").repFont(.bodyStrong)
                Text(d.kind == "rest" ? d.focus : "\(d.items.reduce(0) { $0 + $1.sets }) sets · \(mins) min · ends \(TimeModel.endText(s.gymStartMin, mins))" + (s.trainingDays.contains(d.weekday) ? "" : " · not a training day"))
                    .repFont(.small).foregroundStyle(RepColor.muted)
            }
            .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            if d.kind != "rest" { Image(systemName: "chevron.right").foregroundStyle(RepColor.stroke).accessibilityHidden(true) }
        }
        .padding(16).card(18).accessibilityElement(children: .combine)
    }
}

struct PlanDayView: View {
    @Environment(AppModel.self) private var app
    var dayId: Int
    @State private var open: UUID?
    @State private var library: Library?

    private enum Library: Identifiable { case add, swap(PlanItem); var id: String { if case .swap(let i) = self { i.id.uuidString } else { "add" } } }

    var body: some View {
        if let day = app.repo.data.planDays[dayId] {
            let mins = app.repo.planMinutes(day.items), over = mins > TimeModel.capMin
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(alignment: .firstTextBaseline, spacing: 0) {
                        Text(day.name).repFont(.title).foregroundStyle(RepColor.kind(day.kind)).accessibilityAddTraits(.isHeader)
                        Text(" · \(DayNames.long(day.weekday))s").repFont(.heading).foregroundStyle(RepColor.muted)
                    }
                    Text("\(plural(day.items.count, "exercise")) · \(day.items.reduce(0) { $0 + $1.sets }) sets · \(mins) min · ends \(TimeModel.endText(app.settings.gymStartMin, mins))\(over ? " · over the 55 min cap" : "")")
                        .repFont(.small).foregroundStyle(over ? RepColor.emberText : RepColor.muted)
                    ForEach(Array(day.items.enumerated()), id: \.element.id) { i, item in row(day, i, item) }
                    OutlineButton("+ Add exercise from library") { library = .add }
                    Text("The library lists the same muscles first. Changes apply from the next \(DayNames.long(day.weekday)); logs keep their history.").repFont(.small).foregroundStyle(RepColor.muted)
                }
                .page()
            }
            .background(RepColor.ground).navigationBarTitleDisplayMode(.inline)
            .sheet(item: $library) { l in LibrarySheet(base: base(l)) { pick(l, $0) }.environment(app) }
        }
    }

    private func edit(_ change: (inout PlanDay) -> Void) { app.save { try $0.editDay(dayId, change) } }
    private func update(_ id: UUID, _ change: (inout PlanItem) -> Void) {
        edit { d in if let i = d.items.firstIndex(where: { $0.id == id }) { change(&d.items[i]) } }
    }
    private func base(_ l: Library) -> Exercise? { if case .swap(let i) = l { app.repo.exercise(i.exerciseId) } else { nil } }
    private func pick(_ l: Library, _ e: Exercise) {
        switch l {
        case .add: edit { $0.items.append(PlanItem(exerciseId: e.id, sets: 3, repLo: 10, repHi: 12, restSec: 60)) }
        case .swap(let i): update(i.id) { $0.exerciseId = e.id }
        }
    }

    private func row(_ day: PlanDay, _ i: Int, _ item: PlanItem) -> some View {
        let e = app.repo.exercise(item.exerciseId), name = e?.name ?? item.exerciseId
        let flagged = app.repo.data.pain[item.exerciseId] != nil, isOpen = open == item.id
        return VStack(spacing: 0) {
            HStack(spacing: 4) {
                VStack(spacing: 0) {
                    move("chevron.up", "Move \(name) up", i > 0) { edit { $0.items.swapAt(i, i - 1) } }
                    move("chevron.down", "Move \(name) down", i < day.items.count - 1) { edit { $0.items.swapAt(i, i + 1) } }
                }
                Button { withAnimation { open = isOpen ? nil : item.id } } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(name).repFont(.bodyStrong)
                            Text(schemeText(item.sets, item.repLo, item.repHi, item.restSec, e)).repFont(.small).foregroundStyle(RepColor.muted)
                        }
                        .multilineTextAlignment(.leading)
                        Spacer(minLength: 0)
                        if flagged { Text("PAIN").repFont(.label).foregroundStyle(RepColor.dangerText).padding(.horizontal, 8).padding(.vertical, 4).background(RepColor.danger.opacity(0.25), in: .rect(cornerRadius: 8)) }
                    }
                    .frame(minHeight: 80).contentShape(.rect)
                }
                .buttonStyle(.plain).accessibilityHint(isOpen ? "Closes the editor" : "Opens the editor")
            }
            .padding(.trailing, 12)
            if isOpen {
                VStack(alignment: .leading, spacing: 8) {
                    StepperRow(name: "Sets", value: "\(item.sets)", minus: { update(item.id) { $0.sets = max(1, $0.sets - 1) } }, plus: { update(item.id) { $0.sets = min(6, $0.sets + 1) } })
                    StepperRow(name: "Reps", value: "\(item.repLo)–\(item.repHi)", minus: { update(item.id) { if $0.repLo > 1 { $0.repLo -= 1; $0.repHi -= 1 } } }, plus: { update(item.id) { $0.repLo += 1; $0.repHi += 1 } })
                    StepperRow(name: "Rest", value: restText(item.restSec), minus: { update(item.id) { $0.restSec = max(30, $0.restSec - 30) } }, plus: { update(item.id) { $0.restSec = min(180, $0.restSec + 30) } })
                    OutlineButton("Swap from library") { library = .swap(item) }
                    if flagged { OutlineButton("Clear pain flag") { app.save { try $0.clearPain(item.exerciseId) } } }
                    Button("Remove from \(day.name)") { edit { $0.items.removeAll { $0.id == item.id } } }.buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.danger)
                }
                .padding(12)
            }
        }
        .card(18, border: isOpen ? RepColor.ember : .clear)
    }

    private func move(_ icon: String, _ label: String, _ enabled: Bool, _ action: @escaping () -> Void) -> some View {
        Button { withAnimation { action() } } label: { Image(systemName: icon).foregroundStyle(enabled ? RepColor.muted : RepColor.surface3).frame(width: 44, height: 40).contentShape(.rect) }
            .buttonStyle(.plain).disabled(!enabled).accessibilityLabel(label)
    }
}

private struct LibrarySheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    var base: Exercise?
    var pick: (Exercise) -> Void
    var body: some View {
        let same = (base?.swaps ?? []).compactMap(app.repo.exercise).filter(\.available)
        let rest = app.repo.exercises.filter { e in e.available && e.id != base?.id && !(base?.swaps.contains(e.id) ?? false) }
        NavigationStack {
            List {
                if !same.isEmpty { Section("Same muscles") { ForEach(same) { row($0) } } }
                Section(same.isEmpty ? "All machines" : "Everything else") { ForEach(rest) { row($0) } }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(base.map { "Swap \($0.shortName.lowercased())" } ?? "Add an exercise").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .sheetStyle()
    }
    private func row(_ e: Exercise) -> some View {
        Button { pick(e); dismiss() } label: {
            VStack(alignment: .leading, spacing: 2) {
                Text(e.name).repFont(.bodyStrong).foregroundStyle(RepColor.ink)
                Text(e.muscles).repFont(.small).foregroundStyle(RepColor.muted)
            }
        }
        .listRowBackground(RepColor.surface3)
    }
}
