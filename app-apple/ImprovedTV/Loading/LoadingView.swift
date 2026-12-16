import ImprovedTVCore
import SwiftUI

/// Chargement bloquant (comme sur Android) : étapes cochées une à une ; en échec, Réessayer ou Playlists.
struct LoadingView: View {
    @EnvironmentObject private var model: AppModel
    let load: ManualLoad

    var body: some View {
        VStack(alignment: .leading, spacing: 28) {
            Text("Chargement de « \(load.title) »").font(.title2)
            ForEach(model.core.stepLines(load: load), id: \.label) { line in
                HStack(spacing: 16) {
                    Image(systemName: Self.icon(line.status))
                        .foregroundStyle(line.status == "failed" ? Color.red : Color.accentColor)
                    Text(line.label)
                    if line.status == "unavailable" { Text("(indisponible)").foregroundStyle(.secondary) }
                    if line.status == "running" { ProgressView() }
                }
                .font(.title3)
            }
            if let failure = load.failure {
                Text(failure).foregroundStyle(.red)
                HStack(spacing: 24) {
                    Button("Réessayer") { _ = model.core.session.retryManualLoad() }
                    Button("Playlists") { model.core.session.leaveManualLoadToPlaylists() }
                }
            }
        }
        .padding(80)
    }

    private static func icon(_ status: String) -> String {
        switch status {
        case "done", "unavailable": return "checkmark.circle.fill"
        case "failed": return "exclamationmark.triangle.fill"
        case "running": return "arrow.triangle.2.circlepath"
        default: return "circle"
        }
    }
}
