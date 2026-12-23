import RepCore
import SwiftUI

/// A running session: warm-up, exercise pages, cool-down, with the rest timer on top.
struct SessionView: View {
    @Environment(AppModel.self) private var app
    var sid: Int
    @State private var restOpen = true
    @State private var confirmEnd = false

    var body: some View {
        if let s = app.repo.data.sessions[sid], s.phase != .done {
            let name = app.repo.data.planDays[s.planDayId]?.name ?? "Session"
            ZStack {
                switch s.phase {
                case .warmup:
                    WarmupView(sid: sid, name: name, back: { app.cover = nil }) { app.save { try $0.setPhase(sid, .train, idx: 0) } }
                case .cooldown:
                    CooldownView(sid: sid, name: name, back: { app.save { try $0.setPhase(sid, .train) } }) { app.end(session: sid) }
                default:
                    TrainView(sid: sid, name: name, week: s.week, start: s.currentIdx, covered: app.rest.state != nil && restOpen,
                              quit: { confirmEnd = true }, openRest: { restOpen = true })
                }
                if let r = app.rest.state, restOpen {
                    RestView(rest: r) { withAnimation { restOpen = false } }.transition(.opacity).zIndex(1)
                        .accessibilityAddTraits(.isModal)
                }
            }
            .background(RepColor.ground)
            .onChange(of: app.rest.state?.endsAt) { _, new in if new != nil { restOpen = true } }
            .alert("End the session?", isPresented: $confirmEnd) {
                Button("Save and end") { app.end(session: sid) }
                Button("Keep going", role: .cancel) {}
            } message: {
                Text("Everything you've logged is saved. Exercises you didn't touch are skipped, not failed.")
            }
        } else {
            RepColor.ground.ignoresSafeArea()
        }
    }
}

private struct SetRef: Identifiable { var se: UUID, idx: Int; var id: String { "\(se)-\(idx)" } }
private struct SwapRef: Identifiable { var item: SessionItem, hurts: Bool; var id: UUID { item.id } }

private struct TrainView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var phase
    var sid: Int, name: String, week: Int, start: Int
    /// The rest screen is on top, so the video waits.
    var covered: Bool
    var quit: () -> Void
    var openRest: () -> Void

    @State private var page: UUID?
    @State private var video = VideoController()
    @State private var editSet: SetRef?
    @State private var swapping: SwapRef?
    @State private var howTo: SessionItem?
    @State private var rating: SessionItem?
    @State private var replacing: SessionItem?
    @State private var looping: SessionItem?

    var body: some View {
        let items = app.repo.sessionItems(sid)
        if items.isEmpty {
            RepColor.ground.onAppear { coolDown() }
        } else {
            let i = items.firstIndex { $0.id == page } ?? min(max(0, start), items.count - 1), current = items[i]
            let canStream = app.network.canStream(onData: app.settings.videoOnData)
            VStack(spacing: 0) {
                if let go = app.rest.go {
                    Button { app.rest.clearGo() } label: {
                        Text("Go: \(go)").repFont(.heading).foregroundStyle(RepColor.ground).frame(maxWidth: .infinity, minHeight: 56).background(RepColor.ember, in: .rect(cornerRadius: 16))
                    }
                    .buttonStyle(.plain).padding(12).accessibilityHint("Hides this message")
                }
                videoArea(current, canStream)
                VideoProgress(video: video)
                controls(current, i, items.count)
                TabView(selection: Binding { current.id } set: { page = $0 }) {
                    ForEach(items) { item in
                        ExercisePage(item: item, week: week, settings: app.settings,
                                     edit: { editSet = SetRef(se: item.id, idx: $0) }, toggle: { toggle(item, $0) },
                                     rate: { idx, r in app.save { try $0.rate(sid, item.id, idx: idx, r) } }, howTo: { howTo = item })
                            .tag(item.id)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                if let r = app.rest.state, !covered { RestPill(rest: r, open: openRest) }
                BottomBar {
                    OutlineButton("Machine taken") { swapping = SwapRef(item: current, hurts: false) }
                    OutlineButton("Hurts") { swapping = SwapRef(item: current, hurts: true) }.frame(maxWidth: 90)
                    PrimaryButton("Finish exercise") { finish(current) }
                }
            }
            .task(id: VideoKey(id: current.e.videoId, start: current.e.loopStart, end: current.e.loopEnd, page: current.id, stream: canStream)) {
                app.save { try $0.setIndex(sid, i) }
                guard canStream else { return video.setPlaying(false) }
                video.retry()
                video.show(current.e.videoId, start: current.e.loopStart, end: current.e.loopEnd, playing: !covered && phase == .active)
            }
            .onChange(of: covered || phase != .active) { _, hidden in video.setPlaying(!hidden && canStream) }
            .onDisappear { video.setPlaying(false) }
            .sheet(item: $editSet) { r in
                if let item = app.repo.sessionItems(sid).first(where: { $0.id == r.se }) { SetSheet(sid: sid, item: item, idx: r.idx).environment(app) }
            }
            .sheet(item: $swapping) { SwapSheet(sid: sid, item: $0.item, hurts: $0.hurts).environment(app) }
            .sheet(item: $howTo) { item in HowToSheet(item: item) { howTo = nil; replacing = item }.environment(app) }
            .sheet(item: $replacing) { item in ReplaceVideoSheet { id in app.save { try $0.replaceVideo(item.e.id, with: id) } } }
            .sheet(item: $looping) { item in
                LoopSheet(start: item.e.loopStart, end: item.e.loopEnd, now: Int(video.second)) { s, e in app.save { try $0.setLoop(item.e.id, start: s, end: e) } }
            }
            .confirmationDialog("Reps left on the last set?", isPresented: Binding { rating != nil } set: { if !$0 { rating = nil } }, titleVisibility: .visible, presenting: rating) { item in
                ForEach(Rir.allCases, id: \.self) { r in
                    Button(r.label) {
                        if let last = item.se.log.last(where: \.done) { app.save { try $0.rate(sid, item.id, idx: last.idx, r) } }
                        next(after: item)
                    }
                }
            }
        }
    }

    private struct VideoKey: Hashable { var id: String, start: Int, end: Int, page: UUID, stream: Bool }

    // The video is swapped out, never covered, when there is something to say instead.
    @ViewBuilder private func videoArea(_ item: SessionItem, _ canStream: Bool) -> some View {
        Group {
            if !canStream {
                message("Video needs data", "Setup and steps are in How to. Logging works offline.")
            } else if video.failed {
                message("Video unavailable", "It was removed or can't be embedded.") { OutlineButton("Replace video") { replacing = item }.frame(maxWidth: 200) }
            } else {
                YouTubeView(controller: video).accessibilityLabel("Form video for \(item.e.name)")
            }
        }
        .frame(maxWidth: .infinity).aspectRatio(16 / 9, contentMode: .fit).background(RepColor.surface)
    }

    private func message(_ title: String, _ text: String, @ViewBuilder action: () -> some View = { EmptyView() }) -> some View {
        VStack(spacing: 6) {
            Text(title).repFont(.heading)
            Text(text).repFont(.small).foregroundStyle(RepColor.muted).multilineTextAlignment(.center)
            action()
        }
        .padding(16).frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func controls(_ item: SessionItem, _ i: Int, _ count: Int) -> some View {
        HStack(spacing: 0) {
            Button(action: quit) { Image(systemName: "chevron.left").frame(width: 48, height: 48).contentShape(.rect) }.accessibilityLabel("End session")
            Text("\(i + 1) of \(count) · \(name)").repFont(.bodyStrong).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            Button { looping = item } label: {
                Text(loopLabel(start: item.e.loopStart, end: item.e.loopEnd)).repFont(.label).foregroundStyle(RepColor.ink2).padding(.horizontal, 10)
                    .frame(minHeight: 36).background(RepColor.surface3, in: .rect(cornerRadius: 8)).frame(minHeight: 48).contentShape(.rect)
            }
            .accessibilityHint("Sets the part of the video to repeat")
            Button { video.toggleMute() } label: { Image(systemName: video.muted ? "speaker.slash.fill" : "speaker.wave.2.fill").frame(width: 48, height: 48).contentShape(.rect) }
                .accessibilityLabel(video.muted ? "Unmute" : "Mute")
        }
        .buttonStyle(.plain).background(RepColor.surface).dynamicTypeSize(...DynamicTypeSize.accessibility1)
    }

    private func toggle(_ item: SessionItem, _ idx: Int) {
        let wasDone = item.se.log.first { $0.idx == idx }?.done ?? false
        guard let rest = app.save({ try $0.toggleSet(sid, item.id, idx: idx) }) else { return }
        if let rest { app.rest.start(rest, sound: app.settings.alertSound) } else if wasDone { app.rest.skip() }
    }

    private func finish(_ item: SessionItem) { if item.needsRir { rating = item } else { next(after: item) } }

    private func next(after item: SessionItem) {
        app.save { try $0.finishExercise(sid, item.id) }
        app.rest.clearGo() // "Go: set 2" was about the exercise just finished
        let items = app.repo.sessionItems(sid)
        guard let i = items.firstIndex(where: { $0.id == item.id }) else { return }
        if let n = Repo.nextPage(items, after: i) { withAnimation { page = items[n].id } } else { coolDown() }
    }

    private func coolDown() { app.save { try $0.setPhase(sid, .cooldown) } }
}

private struct VideoProgress: View {
    var video: VideoController
    var body: some View {
        let start = Double(video.loopStart), end = video.loopEnd > 0 ? Double(video.loopEnd) : video.duration
        let p = video.duration > 0 ? min(max((video.second - start) / max(1, end - start), 0), 1) : 0
        GeometryReader { g in RepColor.ember.frame(width: g.size.width * p) }.frame(height: 3).background(RepColor.surface3).accessibilityHidden(true)
    }
}

private struct ExercisePage: View {
    var item: SessionItem, week: Int, settings: Settings
    var edit: (Int) -> Void, toggle: (Int) -> Void, rate: (Int, Rir) -> Void, howTo: () -> Void
    @Environment(\.dynamicTypeSize) private var size

    var body: some View {
        let e = item.e, se = item.se, bw = e.loadType == .bodyweight
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(e.name).repFont(.title).accessibilityAddTraits(.isHeader)
                        Text("\(schemeText(se.sets, se.repLo, se.repHi, se.restSec, e)) · week \(week)").repFont(.body).foregroundStyle(RepColor.muted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(alignment: .trailing, spacing: 0) {
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            Text(bw ? "BW" : fmtKg(se.targetKg)).repFont(.hero)
                            if !bw { Text(e.perSide || e.loadType == .plates ? "kg/side" : "kg").repFont(.bodyStrong) }
                        }
                        .foregroundStyle(RepColor.ember)
                        Text(se.calibration ? "start weight" : "today").repFont(.small).foregroundStyle(RepColor.muted)
                    }
                    .accessibilityElement(children: .combine)
                }
                .padding(.top, 14)
                if e.loadType == .plates { Text(plateLine(se.targetKg, smallestPlate: settings.smallestPlate, sledKg: settings.sledKg)).repFont(.small).foregroundStyle(RepColor.ink2) }

                VStack(spacing: 0) {
                    Text(se.reason + (item.pain ? " · pain flag on" : "")).repFont(se.log.count >= 3 ? .small : .body)
                        .padding(.horizontal, 14).padding(.vertical, 10).frame(maxWidth: .infinity, alignment: .leading).background(RepColor.reason)
                    Button(action: howTo) {
                        HStack(spacing: 8) {
                            Image(systemName: "slider.horizontal.3").foregroundStyle(RepColor.muted).accessibilityHidden(true)
                            (Text("Setup: ").foregroundStyle(RepColor.muted) + Text(item.setting.isEmpty ? "tap to save yours" : item.setting)).repFont(.small).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                            Text("How to").repFont(.bodyStrong).foregroundStyle(RepColor.ember)
                        }
                        .padding(.horizontal, 14).frame(minHeight: 48).contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                }
                .background(RepColor.surface).clipShape(.rect(cornerRadius: 16))

                ForEach(Array(se.log.enumerated()), id: \.element.idx) { i, s in setRow(i, s, isLast: i == se.log.count - 1, bw: bw) }
            }
            .page()
        }
    }

    @ViewBuilder private func setRow(_ i: Int, _ s: SetLog, isLast: Bool, bw: Bool) -> some View {
        let last = item.last.indices.contains(i) ? item.last[i] : nil
        let layout = size.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 8))
        layout {
            Text("\(i + 1)").repFont(.number).foregroundStyle(RepColor.muted).frame(minWidth: 28, alignment: .leading).accessibilityLabel("Set \(i + 1)")
            box(bw ? "BW" : "\(fmtKg(s.kg)) kg", "last " + (last.map { bw ? "BW" : fmtKg($0.kg) } ?? "—"), s.done, "Set \(i + 1) weight") { edit(s.idx) }
            box("\(s.reps)", "last " + (last.map { "\($0.reps)" } ?? "—"), s.done, "Set \(i + 1) reps") { edit(s.idx) }
            Button { toggle(s.idx) } label: {
                Image(systemName: "checkmark").font(.title3.weight(.semibold)).foregroundStyle(s.done ? RepColor.ground : RepColor.stroke)
                    .frame(width: 56, height: 56).background(s.done ? RepColor.ember : .clear, in: .rect(cornerRadius: 16))
                    .overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(s.done ? RepColor.ember : RepColor.stroke, lineWidth: 1.5) }.contentShape(.rect)
            }
            .buttonStyle(.plain).animation(.easeOut(duration: 0.15), value: s.done).sensoryFeedback(.impact(weight: .light), trigger: s.done)
            .accessibilityLabel(s.done ? "Set \(i + 1) done. Undo" : "Mark set \(i + 1) done and start rest")
            .accessibilityRemoveTraits(s.done ? [] : .isSelected) // the checkmark picture adds it even when it isn't ticked
        }
        if s.done && (item.se.calibration || isLast) {
            HStack(spacing: 8) {
                Text("Reps left").repFont(.small).foregroundStyle(RepColor.muted)
                ForEach(Rir.allCases, id: \.self) { r in Chip(text: r.label, on: s.rir == r) { rate(s.idx, r) }.accessibilityLabel("\(r.label) reps left") }
            }
        }
    }

    private func box(_ value: String, _ last: String, _ done: Bool, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                Text(value).repFont(.number)
                Text(last).repFont(.tiny).foregroundStyle(RepColor.muted)
            }
            .lineLimit(1).minimumScaleFactor(0.7).padding(.horizontal, 12).padding(.vertical, 6).frame(maxWidth: .infinity, minHeight: 56, alignment: .leading)
            .background(done ? .clear : RepColor.surface2, in: .rect(cornerRadius: 16)).overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(done ? RepColor.line : RepColor.stroke) }.contentShape(.rect)
        }
        .buttonStyle(.plain).accessibilityLabel(label).accessibilityValue("\(value), \(last == "last —" ? "no last time" : last)").accessibilityHint("Changes it")
    }
}
