import CoreImage.CIFilterBuiltins
import ImprovedTVCore
import SwiftUI

/// « Ajouter à distance » : identifiant, code et code QR de l'Apple TV ; la playlist se gère depuis un téléphone.
struct RemoteAddView: View {
    @EnvironmentObject private var model: AppModel
    let onType: () -> Void
    @State private var identity: DeviceIdentity?
    @State private var problem: String?
    private let timer = Timer.publish(every: 5, on: .main, in: .common).autoconnect()

    var body: some View {
        HStack(alignment: .center, spacing: 80) {
            VStack(alignment: .leading, spacing: 28) {
                Text("Ajouter une playlist").font(.title)
                if let identity {
                    Text("Scanne le code avec ton téléphone, ou ouvre la page de gestion et saisis :")
                        .foregroundStyle(.secondary)
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Identifiant : \(identity.id)").font(.title3.monospaced())
                        Text("Code : \(model.core.formatCode(code: identity.code))").font(.title3.monospaced())
                    }
                    Text("La playlist apparaîtra ici quelques secondes après l’avoir enregistrée.")
                        .foregroundStyle(.secondary)
                } else if let problem {
                    Text(problem).foregroundStyle(.red)
                } else {
                    ProgressView("Préparation…")
                }
                HStack(spacing: 24) {
                    Button("Saisir l’adresse ici", action: onType)
                    if model.activePlaylist != nil {
                        Button("Retour") { model.core.session.closePlaylists() }
                    }
                }
            }
            if let identity, let image = QRCode.image(model.core.remotePageUrl(identity: identity)) {
                Image(uiImage: image)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 420, height: 420)
                    .padding(20)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
            }
        }
        .padding(80)
        .task { await enable() }
        .onReceive(timer) { _ in
            guard identity != nil else { return }
            Task { try? await model.core.syncRemoteNow() }
        }
    }

    private func enable() async {
        if model.remote?.configured == false {
            problem = "Le service de gestion à distance n’est pas encore en ligne. En attendant : « Saisir l’adresse ici »."
            return
        }
        do {
            identity = try await model.core.enableRemote()
        } catch {
            problem = "Service de gestion à distance injoignable : réessaie dans un instant."
        }
    }
}

enum QRCode {
    static func image(_ text: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage?.transformed(by: CGAffineTransform(scaleX: 12, y: 12)),
              let cgImage = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}
