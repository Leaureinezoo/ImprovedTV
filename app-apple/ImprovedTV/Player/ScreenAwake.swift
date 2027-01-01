import UIKit

/// Empêche l'économiseur d'écran, puis la veille de l'Apple TV, tant qu'un lecteur joue. AVPlayer s'en charge en
/// principe seul, mais pas mpv (retour du 01/01) ; la règle est donc la même pour les trois lecteurs. En pause, la
/// veille redevient possible.
@MainActor
enum ScreenAwake {
    private static var players: Set<ObjectIdentifier> = []

    static func set(_ playing: Bool, for player: AnyObject) {
        if playing { players.insert(ObjectIdentifier(player)) } else { players.remove(ObjectIdentifier(player)) }
        UIApplication.shared.isIdleTimerDisabled = !players.isEmpty
    }
}
