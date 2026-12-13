import SwiftUI
import QuadoCore

/// Runs Quado's shared Kotlin engine (QuadoCore) on the phone: the crypto checks, and one typed
/// line read the way Quado reads it. Text shown here follows the app's rules (no dashes).
struct ContentView: View {
    @State private var checks: [String] = []
    @State private var line = "Dentist tomorrow at 3pm"
    @State private var answer = ""

    var body: some View {
        NavigationStack {
            List {
                Section("Quado's engine on this iPhone") {
                    if checks.isEmpty { ProgressView() }
                    ForEach(checks, id: \.self) { Text($0) }
                }
                Section("Tell Quado") {
                    TextField("Dentist tomorrow at 3pm", text: $line)
                        .onSubmit(ask)
                    Button("Ask Quado", action: ask)
                    if !answer.isEmpty { Text(answer) }
                }
                Section {
                    Text("A test build. The real Quado screens come next.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Quado Check")
        }
        .task {
            // _Concurrency.Task: Quado's own Task (a to do) comes in with QuadoCore.
            checks = await _Concurrency.Task.detached { PhoneCheck.shared.run() }.value
        }
    }

    private func ask() {
        answer = PhoneCheck.shared.tell(line: line)
    }
}
