import ImprovedTVCore
import SwiftUI

/// Pavé du code à 4 chiffres, pensé pour la télécommande : chiffres en grille, effacer, Annuler.
/// [submit] vérifie le code (essais comptés par le cœur) ; le code bon est passé à [onSuccess].
struct PinPadView: View {
    let title: String
    let subtitle: String
    let submit: (String) -> PinResult
    let onSuccess: (String) -> Void
    let onCancel: () -> Void
    @State private var pin = ""
    @State private var message: String?

    var body: some View {
        VStack(spacing: 32) {
            Image(systemName: "lock.fill").font(.largeTitle)
            Text(title).font(.title2.bold())
            Text(subtitle).foregroundStyle(.secondary).multilineTextAlignment(.center)
            HStack(spacing: 24) {
                ForEach(0..<4, id: \.self) { index in
                    Circle()
                        .fill(index < pin.count ? Color.primary : Color.secondary.opacity(0.3))
                        .frame(width: 28, height: 28)
                }
            }
            if let message { Text(message).foregroundStyle(.red) }
            DigitPad(onDigit: type, onDelete: { if !pin.isEmpty { pin.removeLast() } })
            Button("Annuler", action: onCancel)
        }
        .padding(60)
        .onExitCommand(perform: onCancel)
    }

    private func type(_ digit: Int) {
        guard pin.count < 4 else { return }
        pin.append(String(digit))
        guard pin.count == 4 else { return }
        let entered = pin
        let result = submit(entered)
        pin = ""
        if result.ok {
            message = nil
            onSuccess(entered)
        } else {
            message = result.message
        }
    }
}

/// Saisie d'un nouveau code, deux fois.
struct NewPinView: View {
    let title: String
    let onDone: (String) -> Void
    let onCancel: () -> Void
    @State private var first: String?
    @State private var pin = ""
    @State private var message: String?

    var body: some View {
        VStack(spacing: 32) {
            Text(title).font(.title2.bold())
            Text(first == nil ? "Choisis un code à 4 chiffres." : "Saisis-le une seconde fois.").foregroundStyle(.secondary)
            HStack(spacing: 24) {
                ForEach(0..<4, id: \.self) { index in
                    Circle()
                        .fill(index < pin.count ? Color.primary : Color.secondary.opacity(0.3))
                        .frame(width: 28, height: 28)
                }
            }
            if let message { Text(message).foregroundStyle(.red) }
            DigitPad(onDigit: type, onDelete: { if !pin.isEmpty { pin.removeLast() } })
            Button("Annuler", action: onCancel)
        }
        .padding(60)
        .onExitCommand(perform: onCancel)
    }

    private func type(_ digit: Int) {
        guard pin.count < 4 else { return }
        pin.append(String(digit))
        guard pin.count == 4 else { return }
        if let first {
            if first == pin {
                onDone(pin)
            } else {
                message = "Les deux codes sont différents. Recommence."
                self.first = nil
            }
        } else {
            first = pin
            message = nil
        }
        pin = ""
    }
}

private struct DigitPad: View {
    let onDigit: (Int) -> Void
    let onDelete: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            ForEach([[1, 2, 3], [4, 5, 6], [7, 8, 9]], id: \.self) { row in
                HStack(spacing: 16) {
                    ForEach(row, id: \.self) { digit in key(digit) }
                }
            }
            HStack(spacing: 16) {
                Color.clear.frame(width: 120, height: 80)
                key(0)
                Button(action: onDelete) { Image(systemName: "delete.left").frame(width: 120, height: 80) }
            }
        }
    }

    private func key(_ digit: Int) -> some View {
        Button { onDigit(digit) } label: {
            Text(String(digit)).font(.title2.monospacedDigit()).frame(width: 120, height: 80)
        }
    }
}
