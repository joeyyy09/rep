import RepCore
import SwiftUI

struct EatView: View {
    @Environment(AppModel.self) private var app
    @State private var picked: RepCore.Day?
    @State private var quickAdd = false
    @State private var shopping = false
    @State private var importing = false

    var body: some View {
        let monday = app.today.monday
        // A day picked last week falls back to today.
        let date = picked.flatMap { $0.monday == monday ? $0 : nil } ?? app.today
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(date.longText).repFont(.body).foregroundStyle(RepColor.muted)
                    HStack(alignment: .firstTextBaseline) {
                        Text("Eat").repFont(.display).accessibilityAddTraits(.isHeader)
                        Spacer()
                        Text("Gym \(TimeModel.endText(app.settings.gymStartMin, 0))").repFont(.small).foregroundStyle(RepColor.muted)
                    }
                }
                .padding(.top, 16)
                dayStrip(monday, date)
                if let plan = app.mealPlan { content(app.repo.eatModel(plan, date)) } else { noPlan }
            }
            .page()
        }
        .background(RepColor.ground).toolbar(.hidden, for: .navigationBar)
        .jsonImporter(isPresented: $importing, app: app)
        .sheet(isPresented: $quickAdd) { QuickAddSheet(presets: app.mealPlan?.quickAdd ?? []) { f in app.save { try $0.quickAdd(f, date) } } }
        .sheet(isPresented: $shopping) { if let plan = app.mealPlan { ShoppingSheet(items: plan.shopping, week: monday).environment(app) } }
    }

    private func dayStrip(_ monday: RepCore.Day, _ selected: RepCore.Day) -> some View {
        HStack(spacing: 0) {
            ForEach(0..<7, id: \.self) { k in
                let d = monday.adding(k), on = d == selected
                Button { picked = d } label: {
                    VStack(spacing: 2) {
                        Text(DayNames.short(k + 1)).repFont(.bodyStrong).foregroundStyle(on ? RepColor.ink : RepColor.ink2)
                        Text("\(d.dayOfMonth)").repFont(.small).foregroundStyle(d == app.today ? RepColor.ember : RepColor.muted)
                    }
                    .frame(maxWidth: .infinity, minHeight: 52).background(on ? RepColor.surface : .clear, in: .rect(cornerRadius: 14))
                    .overlay { RoundedRectangle(cornerRadius: 14).strokeBorder(on ? RepColor.stroke : .clear, lineWidth: 1.5) }.contentShape(.rect)
                }
                .buttonStyle(.plain).accessibilityLabel("\(DayNames.long(k + 1)) \(d.dayOfMonth)").accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
    }

    private var noPlan: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Load your meal plan").repFont(.heading)
            Text("Your plan lives in a meal-plan.json file, so it stays on your phone and out of the app's public code. Save the file to Files, then pick it here. You can replace it any time in Settings.").repFont(.body).foregroundStyle(RepColor.muted)
            PrimaryButton("Choose meal-plan.json") { importing = true }.padding(.top, 8)
        }
        .padding(20).card()
    }

    @ViewBuilder private func content(_ m: EatModel) -> some View {
        totals(m)
        if m.meals.isEmpty { Text("No meals planned for this day.").repFont(.body).foregroundStyle(RepColor.muted) }
        ForEach(Array(m.meals.enumerated()), id: \.offset) { _, meal in mealCard(m, meal) }
        if !m.extras.isEmpty {
            SectionLabel("Also eaten")
            ForEach(m.extras) { l in
                HStack {
                    VStack(alignment: .leading, spacing: 2) { Text(l.name).repFont(.bodyStrong); Text("\(l.kcal) kcal · \(fmtG(l.protein)) protein").repFont(.small).foregroundStyle(RepColor.muted) }
                    Spacer()
                    Button { app.save { try $0.removeMeal(l.id) } } label: { Image(systemName: "xmark").foregroundStyle(RepColor.muted) }.buttonStyle(.roomy).accessibilityLabel("Remove \(l.name)")
                }
            }
        }
        HStack(spacing: 10) {
            OutlineButton("+ Quick add") { quickAdd = true }
            HStack(spacing: 0) {
                StepButton(plus: false, label: "One glass less") { app.save { try $0.addWater(-1, m.date) } }
                VStack(spacing: 0) { Text("\(m.water) / 8").repFont(.bodyStrong); Text("glasses").repFont(.small).foregroundStyle(RepColor.muted) }.frame(maxWidth: .infinity).accessibilityElement(children: .ignore).accessibilityLabel("\(m.water) of 8 glasses of water")
                StepButton(plus: true, label: "One more glass") { app.save { try $0.addWater(1, m.date) } }
            }
            .frame(minHeight: 56).background(RepColor.surface, in: .rect(cornerRadius: 28))
        }
        if !m.note.trimmingCharacters(in: .whitespaces).isEmpty { Text(m.note).repFont(.body).foregroundStyle(RepColor.ink2) }
        HStack(spacing: 10) {
            if !m.plan.shopping.isEmpty { OutlineButton("Shopping list") { shopping = true } }
            if !m.plan.recipes.isEmpty {
                NavigationLink { RecipeListView() } label: {
                    Text("All recipes").repFont(.bodyStrong).frame(maxWidth: .infinity, minHeight: 56).overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(RepColor.stroke) }.contentShape(.rect)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func totals(_ m: EatModel) -> some View {
        HStack(spacing: 20) {
            ZStack {
                Ring(progress: Double(m.kcal) / Double(m.plan.kcalTarget), stroke: 10)
                Ring(progress: m.protein / Double(m.plan.proteinTarget), stroke: 10, color: RepColor.protein).padding(16)
            }
            .frame(width: 104, height: 104)
            VStack(alignment: .leading, spacing: 6) {
                total("Calories", grouped(m.kcal), " / \(grouped(m.plan.kcalTarget))", RepColor.ember)
                total("Protein", fmtG(m.protein), " / \(m.plan.proteinTarget) g", RepColor.protein)
            }
        }
        .padding(20).card()
    }
    private func total(_ name: String, _ value: String, _ of: String, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 6) { Circle().fill(c).frame(width: 8, height: 8); Text(name).repFont(.small).foregroundStyle(RepColor.muted) }
            HStack(alignment: .firstTextBaseline, spacing: 0) { Text(value).repFont(.number); Text(of).repFont(.body).foregroundStyle(RepColor.muted) }
        }
        .accessibilityElement(children: .combine)
    }

    private func mealCard(_ m: EatModel, _ meal: MealPlan.Meal) -> some View {
        let eaten = m.eaten(meal)
        let sub = !meal.logLater ? "\(meal.kcal) kcal · \(fmtG(meal.protein)) protein"
            : m.remainingKcal > 0 || m.remainingProtein > 0 ? "Log it with Quick add. With the rest of today's plan, it needs about \(grouped(m.remainingKcal)) kcal and \(fmtG(m.remainingProtein)) protein."
            : "Log it with Quick add. The rest of today's plan already covers your targets."
        return HStack(spacing: 8) {
            if meal.logLater { Color.clear.frame(width: 48, height: 1) } else {
                RoundTick(done: eaten, label: "\(meal.name), eaten") { app.save { try $0.toggleMeal(meal, m.date) } }
            }
            VStack(alignment: .leading, spacing: 2) {
                Text([meal.slot, meal.time, meal.tag ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")).repFont(.small).foregroundStyle(RepColor.muted)
                Text(meal.name).repFont(.bodyStrong)
                Text(sub).repFont(.small).foregroundStyle(RepColor.muted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Group {
                if meal.logLater { Button("Log") { quickAdd = true } } else if let r = meal.recipe {
                    NavigationLink("Recipe") { RecipeView(id: r) }.accessibilityLabel("Recipe for \(meal.name)")
                }
            }
            .repFont(.bodyStrong).foregroundStyle(RepColor.ember).buttonStyle(.roomy)
        }
        .padding(.vertical, 10).padding(.horizontal, 8).card()
    }
}

private struct QuickAddSheet: View {
    @Environment(\.dismiss) private var dismiss
    var presets: [MealPlan.Food]
    var add: (MealPlan.Food) -> Void
    @State private var name = ""
    @State private var kcal = ""
    @State private var protein = ""

    var body: some View {
        NavigationStack {
            Form {
                if !presets.isEmpty {
                    Section {
                        ForEach(Array(presets.enumerated()), id: \.offset) { _, f in
                            Button { add(f); dismiss() } label: {
                                HStack {
                                    Text(f.name).repFont(.bodyStrong).foregroundStyle(RepColor.ink)
                                    Spacer()
                                    Text("\(f.kcal) kcal · \(fmtG(f.protein))").repFont(.small).foregroundStyle(RepColor.muted)
                                    Image(systemName: "plus").foregroundStyle(RepColor.ember).accessibilityHidden(true)
                                }
                            }
                        }
                    }
                }
                Section("Something else") {
                    TextField("What (optional)", text: $name)
                    TextField("kcal", text: $kcal).keyboardType(.numberPad).onChange(of: kcal) { _, v in kcal = String(v.filter(\.isNumber).prefix(4)) }
                    TextField("Protein, g", text: $protein).keyboardType(.decimalPad)
                    Button("Add") {
                        let n = name.trimmingCharacters(in: .whitespaces)
                        // Decimal keyboards use a comma in many regions.
                        let p = Double(protein.replacingOccurrences(of: ",", with: ".")) ?? 0
                        add(.init(name: n.isEmpty ? "Custom" : n, kcal: Int(kcal) ?? 0, protein: p.isFinite ? min(max(p, 0), 999) : 0))
                        dismiss()
                    }
                    .disabled(Int(kcal) == nil)
                }
            }
            .scrollContentBackground(.hidden).navigationTitle("Quick add").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .sheetStyle()
    }
}

private struct ShoppingSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    var items: [MealPlan.ShopItem], week: RepCore.Day
    var body: some View {
        let ticked = app.repo.data.shopping[week.epoch] ?? []
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    Text("This week · \(items.filter { ticked.contains($0.item) }.count) of \(items.count) bought").repFont(.small).foregroundStyle(RepColor.muted)
                    ForEach(Array(items.enumerated()), id: \.offset) { _, s in
                        let on = ticked.contains(s.item)
                        HStack(spacing: 8) {
                            RoundTick(done: on, label: "\(s.item), bought") { app.save { try $0.toggleShopping(s.item, week: week) } }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.item).repFont(.bodyStrong).foregroundStyle(on ? RepColor.muted : RepColor.ink)
                                if !s.why.isEmpty { Text(s.why).repFont(.small).foregroundStyle(RepColor.muted) }
                            }
                        }
                    }
                }
                .page()
            }
            .navigationTitle("Shopping list").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .sheetStyle()
    }
}
