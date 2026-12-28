import SwiftUI

struct ScoreboardView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        GeometryReader { geometry in
            // Kleine Displays wie das iPhone SE bekommen kleinere Zahlen und Knöpfe.
            let metrics = Metrics(large: geometry.size.height >= 700)
            VStack(spacing: 0) {
                header
                TabStrip()
                dayHint
                HStack(spacing: 4) {
                    TeamColumn(team: 1, metrics: metrics)
                    Rectangle().fill(Color(hex: 0x1A1A1A)).frame(width: 1)
                    TeamColumn(team: 2, metrics: metrics)
                }
                .padding(.horizontal, 8)
                footer
            }
        }
        .background(Color.background.ignoresSafeArea())
        // Alles muss auf einen Bildschirm passen.
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
    }

    private var header: some View {
        HStack(spacing: 6) {
            Text("WATTSCORE")
                .font(20, .bold)
                .tracking(6)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .foregroundColor(.white.opacity(0.7))
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityAddTraits(.isHeader)
            UndoButton()
            Button { model.path = [.history] } label: { HeaderIcon(name: "line.3.horizontal") }
                .buttonStyle(FlatButtonStyle(color: Color(hex: 0x181818)))
                .accessibilityLabel("Spielhistorie öffnen")
                .accessibilityIdentifier("history")
        }
        .padding(EdgeInsets(top: 10, leading: 14, bottom: 6, trailing: 12))
    }

    /// Tagesstand dieser Paarung, sonst der Hinweis zu den Tabs.
    private var dayHint: some View {
        let wins = model.todayWins
        return Text(wins.map { "Heute  \($0)" } ?? "Tab lange drücken = umbenennen oder löschen")
            .font(13)
            .foregroundColor(wins == nil ? .hint : .gold)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .padding(.horizontal, 14)
            .padding(.bottom, 6)
            .accessibilityIdentifier("dayHint")
    }

    private var footer: some View {
        GeometryReader { geometry in
            HStack(spacing: 5) {
                Menu {
                    Picker("Spielziel: \(model.target) Punkte", selection: target) {
                        ForEach(Storage.targets, id: \.self) {
                            Text("\($0) Punkte (gespannt ab \($0 - 2))").tag($0)
                        }
                    }
                    .pickerStyle(.menu)
                    Button("Punkte zurücksetzen") { model.resetPoints() }
                    Menu("Teamname ändern") {
                        Button(model.current.team1Name) { model.askToRename(team: 1) }
                        Button(model.current.team2Name) { model.askToRename(team: 2) }
                    }
                    Button("Aktuelles Spiel umbenennen") { model.sessionRename = model.current }
                    Button("Aktuelles Spiel löschen", role: .destructive) { model.askToDelete(model.current) }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(22, .bold)
                        .foregroundColor(Color(hex: 0xCCCCCC))
                        .frame(width: max(0, (geometry.size.width - 5) / 4), height: 52)
                        .background(Color(hex: 0x141414), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .menuOrder(.fixed)
                .accessibilityLabel("Weitere Optionen")
                .accessibilityIdentifier("menu")
                Button { model.finishGame() } label: {
                    Text("SPIEL BEENDEN")
                        .font(16, .bold)
                        .tracking(1.3)
                        .foregroundColor(.black)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                }
                .buttonStyle(FlatButtonStyle(color: .white, radius: 12))
                .accessibilityIdentifier("finish")
            }
        }
        .frame(height: 52)
        .padding(EdgeInsets(top: 6, leading: 8, bottom: 10, trailing: 8))
    }

    private var target: Binding<Int> {
        Binding(get: { model.target }, set: { model.setTarget($0) })
    }
}

struct Metrics {
    let score: CGFloat
    let pointButton: CGFloat
    let penaltyButton: CGFloat
    let teamName: CGFloat

    init(large: Bool) {
        score = large ? 96 : 48
        pointButton = large ? 60 : 50
        penaltyButton = large ? 54 : 48
        teamName = large ? 44 : 32
    }
}

private struct HeaderIcon: View {
    let name: String

    var body: some View {
        Image(systemName: name)
            .font(17, .semibold)
            .foregroundColor(Color(hex: 0xDDDDDD))
            .frame(width: 56, height: 48)
    }
}

/// Tippen macht rückgängig, langes Drücken zeigt nur, was sich ändern würde.
/// Kein Button, weil der nach dem langen Drücken zusätzlich auslösen würde.
private struct UndoButton: View {
    @EnvironmentObject private var model: AppModel
    @State private var pressed = false

    var body: some View {
        let enabled = model.current.canUndo
        HeaderIcon(name: "arrow.uturn.backward")
            .background(Color(hex: pressed ? 0x333333 : 0x181818), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .opacity(enabled ? 1 : 0.3)
            .contentShape(Rectangle())
            .onTapGesture { model.performUndo() }
            .onLongPressGesture(perform: { model.previewUndo() }, onPressingChanged: { pressed = $0 })
            .allowsHitTesting(enabled)
            .accessibilityElement()
            .accessibilityLabel(model.undoDescription)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { model.performUndo() }
            .accessibilityIdentifier("undo")
            .disabled(!enabled)
    }
}

private struct TabStrip: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(model.sessions.enumerated()), id: \.element.id) { index, session in
                        tab(index, session)
                    }
                    Button { model.addSession() } label: {
                        Text("+")
                            .font(18, .bold)
                            .foregroundColor(Color(hex: 0xCCCCCC))
                            .frame(width: 44, height: 44)
                    }
                    .buttonStyle(FlatButtonStyle(radius: 8))
                    .accessibilityLabel("Neues Spiel hinzufügen")
                    .accessibilityIdentifier("addSession")
                }
                .padding(.horizontal, 14)
            }
            .onAppear { proxy.scrollTo(model.current.id, anchor: .center) }
            .onChange(of: model.current.id) { id in
                withAnimation { proxy.scrollTo(id, anchor: .center) }
            }
        }
        .frame(height: 44)
        .padding(.top, 2)
        .padding(.bottom, 8)
    }

    private func tab(_ index: Int, _ session: GameSession) -> some View {
        let active = index == model.currentIndex
        return Button { model.select(index) } label: {
            Text(model.title(of: session))
                .font(13, .bold)
                .foregroundColor(active ? .black : Color(hex: 0xB0B0B0))
                .padding(.horizontal, 14)
                .frame(minWidth: 44)
                .frame(height: 44)
        }
        .buttonStyle(FlatButtonStyle(color: active ? .white : .button, radius: 8))
        .contextMenu {
            Button("Umbenennen") { model.sessionRename = session }
            Button("Dieses Spiel löschen", role: .destructive) { model.askToDelete(session) }
        }
        .accessibilityAddTraits(active ? .isSelected : [])
        .accessibilityIdentifier("tab\(index)")
        .id(session.id)
    }
}

private struct TeamColumn: View {
    @EnvironmentObject private var model: AppModel
    let team: Int
    let metrics: Metrics

    var body: some View {
        VStack(spacing: 5) {
            TeamCard(team: team, metrics: metrics)
            VStack(spacing: 4) {
                HStack(spacing: 4) {
                    pointButton(2)
                    pointButton(3)
                }
                HStack(spacing: 4) {
                    pointButton(4)
                    pointButton(5)
                }
                pointButton(-2)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func pointButton(_ points: Int) -> some View {
        let negative = points < 0
        let color: UInt32 = negative ? 0xFF5555 : points < 4 ? 0xEEEEEE : 0xCCCCCC
        return Button { model.addPoints(points, to: team) } label: {
            Text(negative ? "\(points)" : "+\(points)")
                .font(points == 2 || points == 3 ? 22 : 21, .bold)
                .tracking(1.5)
                .foregroundColor(Color(hex: color))
                .frame(maxWidth: .infinity)
                .frame(height: negative ? metrics.penaltyButton : metrics.pointButton)
        }
        .buttonStyle(FlatButtonStyle(color: Color(hex: negative ? 0x1A0808 : 0x1E1E1E)))
        .accessibilityLabel("\(model.current.name(of: team)) \(negative ? "minus" : "plus") \(abs(points))")
        .accessibilityIdentifier("team\(team).\(negative ? "minus" : "plus")\(abs(points))")
    }
}

private struct TeamCard: View {
    private static let movesShown = 10

    @EnvironmentObject private var model: AppModel
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let team: Int
    let metrics: Metrics
    @State private var scale: CGFloat = 1
    @State private var shakes: CGFloat = 0

    private enum Status { case open, close, tense, won }

    private var score: Int { model.current.score(of: team) }

    private var status: Status {
        let missing = model.target - score
        return missing <= 0 ? .won : missing <= 2 ? .tense : missing <= 5 ? .close : .open
    }

    var body: some View {
        VStack(spacing: 0) {
            name
            Text("\(score)")
                .font(.system(size: metrics.score, weight: .bold))
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .foregroundColor(status == .won ? .gold : status == .tense ? .hot : .white)
                .scaleEffect(scale)
                .modifier(Shake(animatableData: shakes))
                .accessibilityLabel("\(model.current.name(of: team)), \(score) Punkte")
                .accessibilityIdentifier("score\(team)")
            progress
            statusText.frame(height: 20)
            moveLog
        }
        .padding(EdgeInsets(top: 2, leading: 6, bottom: 8, trailing: 6))
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .modifier(CardLook(won: status == .won, tense: status == .tense))
        .contentShape(Rectangle())
        .onLongPressGesture { model.askToRename(team: team) }
        .onChange(of: model.lastChange) { change in
            if let change, change.team == team, !reduceMotion { animate(change.positive) }
        }
    }

    private var name: some View {
        Button { model.askToRename(team: team) } label: {
            HStack(spacing: 6) {
                Text(model.current.name(of: team))
                    .font(15, .bold)
                    .tracking(2.2)
                    .lineLimit(2)
                    .minimumScaleFactor(0.7)
                    .multilineTextAlignment(.center)
                    .foregroundColor(.white.opacity(0.92))
                Image(systemName: "pencil")
                    .font(13, .bold)
                    .foregroundColor(.hint)
            }
            .padding(.horizontal, 8)
            .frame(minHeight: metrics.teamName)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(model.current.name(of: team)), Team umbenennen")
        .accessibilityIdentifier("team\(team).name")
    }

    private var progress: some View {
        let color: Color = switch status {
        case .won: .gold
        case .tense: .hot
        case .close: Color(hex: 0xFFC857)
        case .open: .white
        }
        return GeometryReader { geometry in
            RoundedRectangle(cornerRadius: 3).fill(Color(hex: 0x1F1F1F))
            RoundedRectangle(cornerRadius: 3).fill(color)
                .frame(width: geometry.size.width * min(1, CGFloat(score) / CGFloat(model.target)))
                .animation(.easeInOut(duration: 0.26), value: score)
        }
        .frame(height: 7)
        .padding(.top, 2)
        .padding(.bottom, 3)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var statusText: some View {
        switch status {
        case .won: Text("GEWONNEN").font(12, .bold).tracking(2.4).foregroundColor(.gold)
        // Nur der Schriftzug pulsiert, Name und Punkte bleiben gut lesbar.
        case .tense: PulsingText(text: "GESPANNT").foregroundColor(.hot)
        case .close, .open: Color.clear
        }
    }

    /// Neuester Eintrag groß und hell, ältere treten zurück.
    private var moveLog: some View {
        let moves = model.current.moves(of: team).prefix(TeamCard.movesShown)
        return Color.clear
            .overlay(alignment: .top) {
                VStack(spacing: 3) {
                    if !moves.isEmpty {
                        Text("ZULETZT").font(9, .bold).tracking(1.4).foregroundColor(.gold)
                    }
                    ForEach(Array(moves.enumerated()), id: \.offset) { index, move in
                        Text(move)
                            .font(index == 0 ? 22 : 16, .bold, .monospaced)
                            .foregroundColor(move.hasPrefix("-") ? Color(hex: 0xFF6B6B) : .white)
                            .opacity(index == 0 ? 1 : max(0.4, 0.75 - Double(index) * 0.05))
                    }
                }
                .fixedSize()
                .padding(.top, 4)
            }
            .clipped()
            // Passt nicht alles hinein, läuft das Protokoll unten weich aus.
            .mask {
                VStack(spacing: 0) {
                    Color.black
                    LinearGradient(colors: [.black, .clear], startPoint: .top, endPoint: .bottom).frame(height: 24)
                }
            }
    }

    private func animate(_ positive: Bool) {
        if positive {
            withAnimation(.easeOut(duration: 0.09)) { scale = 1.15 }
            withAnimation(.spring(response: 0.25, dampingFraction: 0.5).delay(0.09)) { scale = 1 }
        } else {
            withAnimation(.linear(duration: 0.2)) { shakes += 1 }
        }
    }
}

private struct CardLook: ViewModifier {
    let won: Bool
    let tense: Bool

    func body(content: Content) -> some View {
        if won {
            content.card(fill: Color(hex: 0x120E00), border: .gold, width: 1.5)
        } else if tense {
            content.card(fill: Color(hex: 0x120800), border: .hot, width: 1.5)
        } else {
            content.card()
        }
    }
}

private struct Shake: GeometryEffect {
    var animatableData: CGFloat

    func effectValue(size: CGSize) -> ProjectionTransform {
        ProjectionTransform(CGAffineTransform(translationX: 8 * sin(animatableData * .pi * 4), y: 0))
    }
}

private struct PulsingText: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let text: String
    @State private var dimmed = false

    var body: some View {
        Text(text)
            .font(12, .bold)
            .tracking(2.4)
            .opacity(dimmed ? 0.4 : 1)
            .onAppear {
                guard !reduceMotion, UIView.areAnimationsEnabled else { return }
                withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) { dimmed = true }
            }
    }
}
