import RepCore
import SwiftUI

struct RecipeListView: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        ScrollView {
            VStack(spacing: 10) {
                ForEach(app.mealPlan?.recipes ?? []) { r in
                    NavigationLink { RecipeView(id: r.id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) { Text(r.name).repFont(.bodyStrong); if !r.whenText.isEmpty { Text(r.whenText).repFont(.small).foregroundStyle(RepColor.muted) } }
                                .multilineTextAlignment(.leading)
                            Spacer()
                            if r.minutes > 0 { Text("\(r.minutes) min").repFont(.small).foregroundStyle(RepColor.muted) }
                        }
                        .padding(16).card()
                    }
                    .buttonStyle(.plain)
                }
            }
            .page()
        }
        .background(RepColor.ground).navigationTitle("Recipes").navigationBarTitleDisplayMode(.inline)
    }
}

struct RecipeView: View {
    @Environment(AppModel.self) private var app
    var id: String
    var body: some View {
        ScrollView {
            if let r = app.mealPlan?.recipe(id) { content(r).page() } else {
                Text("That recipe isn't in your current meal plan.").repFont(.body).foregroundStyle(RepColor.muted).page()
            }
        }
        .background(RepColor.ground).navigationBarTitleDisplayMode(.inline)
    }

    private func content(_ r: MealPlan.Recipe) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                if !r.whenText.isEmpty { Text(r.whenText).repFont(.body).foregroundStyle(RepColor.muted) }
                Text(r.name).repFont(.title).accessibilityAddTraits(.isHeader)
            }
            ViewThatFits {
                HStack(spacing: 8) { pills(r) }
                VStack(alignment: .leading, spacing: 8) { pills(r) }
            }
            if !r.serving.isEmpty { Text("Numbers are per serving: \(r.serving).").repFont(.small).foregroundStyle(RepColor.muted) }
            if let b = r.batch { Text("Batch: \(b)").repFont(.bodyStrong).foregroundStyle(RepColor.emberText) }
            VStack(alignment: .leading, spacing: 6) {
                Text("Ingredients").repFont(.bodyStrong).accessibilityAddTraits(.isHeader)
                ForEach(Array(r.ingredients.enumerated()), id: \.offset) { _, i in
                    HStack(alignment: .firstTextBaseline) {
                        Text(i.what).repFont(.body)
                        Spacer()
                        if let k = i.kcal { Text("\(k) · \(fmtG(i.protein ?? 0))").repFont(.body).foregroundStyle(RepColor.muted) }
                    }
                }
                Text("Numbers are estimates.").repFont(.small).foregroundStyle(RepColor.muted)
            }
            .padding(20).card()
            Text("Steps").repFont(.heading).accessibilityAddTraits(.isHeader)
            ForEach(Array(r.steps.enumerated()), id: \.offset) { n, s in
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Text("\(n + 1)").repFont(.heading).foregroundStyle(RepColor.muted)
                    Text(s).repFont(.body)
                }
                .accessibilityElement(children: .combine)
            }
        }
    }

    @ViewBuilder private func pills(_ r: MealPlan.Recipe) -> some View {
        pill("≈ \(r.kcal) kcal"); pill("≈ \(fmtG(r.protein)) protein")
        if r.minutes > 0 { pill("\(r.minutes) min") }
    }
    private func pill(_ t: String) -> some View { Text(t).repFont(.body).fixedSize().padding(.horizontal, 14).padding(.vertical, 8).background(RepColor.surface, in: .capsule) }
}
