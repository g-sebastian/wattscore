import SwiftUI

struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.scenePhase) private var scenePhase
    @State private var sessionName = ""

    var body: some View {
        NavigationStack(path: $model.path) {
            ScoreboardView()
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: Route.self) { route in
                    switch route {
                    case .history: HistoryView()
                    case .pairing(let key): PairingView(pairing: key)
                    }
                }
        }
        .tint(.white)
        .overlay(alignment: .bottom) { messages }
        .animation(.easeOut(duration: 0.2), value: model.undoBar?.id)
        .animation(.easeOut(duration: 0.2), value: model.toast)
        .alert(model.alert?.title ?? "", isPresented: isPresented($model.alert), presenting: model.alert) {
            buttons(for: $0)
        } message: {
            Text($0.message)
        }
        .alert("Spiel umbenennen", isPresented: isPresented($model.sessionRename), presenting: model.sessionRename) { session in
            TextField("Name", text: $sessionName)
            Button("OK") { model.rename(session, to: sessionName) }
            Button("Abbrechen", role: .cancel) {}
        }
        .onChange(of: model.sessionRename?.id) { _ in sessionName = model.sessionRename?.label ?? "" }
        .sheet(item: $model.teamRename) { TeamRenameView(request: $0) }
        .onChange(of: scenePhase) { phase in
            if phase == .active { model.resume() }
            if phase == .background { model.pause() }
        }
        .onAppear { model.resume() }
    }

    private func isPresented<T>(_ item: Binding<T?>) -> Binding<Bool> {
        Binding(get: { item.wrappedValue != nil }, set: { if !$0 { item.wrappedValue = nil } })
    }

    @ViewBuilder
    private func buttons(for alert: AppAlert) -> some View {
        switch alert {
        case .win(let session):
            Button("Speichern & Neu") { model.saveAndReset(session) }
            if session.canUndo {
                Button("Rückgängig") { model.performUndo() }
            }
            Button("Schließen", role: .cancel) { model.keepWonGame(session) }
        case .finish(let session, _):
            Button("Speichern") { model.saveAndReset(session) }
            Button("Abbrechen", role: .cancel) {}
        case .deleteSession(let session, _):
            Button("Löschen", role: .destructive) { model.delete(session) }
            Button("Abbrechen", role: .cancel) {}
        case .deleteEntry(let entry):
            Button("Löschen", role: .destructive) { model.delete(entry) }
            Button("Abbrechen", role: .cancel) {}
        case .deletePairing(let key):
            Button("Löschen", role: .destructive) { model.deletePairing(key) }
            Button("Abbrechen", role: .cancel) {}
        case .clearHistory:
            Button("Alles löschen", role: .destructive) { model.clearHistory() }
            Button("Abbrechen", role: .cancel) {}
        case .importHistory(let file, _):
            Button("Hinzufügen") { model.addImported(file) }
            Button("Ersetzen", role: .destructive) { model.replaceHistory(with: file) }
            Button("Abbrechen", role: .cancel) {}
        }
    }

    private var messages: some View {
        VStack(spacing: 8) {
            if let toast = model.toast {
                Text(toast)
                    .font(15)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 12)
                    .background(Color(hex: 0x333333), in: Capsule())
                    .allowsHitTesting(false)
                    .accessibilityIdentifier("toast")
                    .transition(.opacity)
            }
            if let bar = model.undoBar {
                HStack(spacing: 12) {
                    Text(bar.text)
                        .font(15)
                        .lineLimit(2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityIdentifier("undoBarText")
                    Button { model.perform(bar) } label: {
                        Text(bar.action)
                            .font(15, .bold)
                            .foregroundColor(.gold)
                            .frame(minHeight: 52)
                            .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("undoBarAction")
                }
                .padding(.horizontal, 16)
                .background(Color(hex: 0x333333), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .foregroundColor(.white)
        .padding(.horizontal, 8)
        .padding(.bottom, 10)
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
    }
}

struct TeamRenameView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let request: TeamRename
    @State private var name: String
    @FocusState private var focused: Bool

    init(request: TeamRename) {
        self.request = request
        _name = State(initialValue: request.name)
    }

    var body: some View {
        NavigationStack {
            List {
                HStack {
                    TextField("Name", text: $name)
                        .focused($focused)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .submitLabel(.done)
                        .onSubmit { rename(to: name) }
                        .accessibilityIdentifier("teamName")
                    if !name.isEmpty {
                        Button { name = ""; focused = true } label: {
                            Image(systemName: "xmark.circle.fill").foregroundColor(.gray)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Namen leeren")
                    }
                }
                if !request.suggestions.isEmpty {
                    Section("Zuletzt gespielt") {
                        ForEach(request.suggestions, id: \.self) { suggestion in
                            Button(suggestion) { rename(to: suggestion) }.foregroundColor(.white)
                        }
                    }
                }
            }
            .navigationTitle("Team umbenennen")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Abbrechen") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("OK") { rename(to: name) } }
            }
        }
        .tint(.white)
        .preferredColorScheme(.dark)
        .presentationDetents([.medium, .large])
        // Mit Vorschlägen bleibt die Tastatur zu, damit sie nichts verdeckt.
        .onAppear { focused = request.suggestions.isEmpty }
    }

    private func rename(to name: String) {
        model.rename(request, to: name)
        dismiss()
    }
}
