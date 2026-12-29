import Foundation
import ImprovedTVCore
import SwiftUI

/// État de l'app, alimenté par le cœur commun (Kotlin) : playlists, chargement bloquant, gestion à distance.
@MainActor
final class AppModel: ObservableObject {
    let core: AppleCore
    let playback = Playback()
    @Published private(set) var catalogVersion: Int64 = 0
    @Published private(set) var playlists: [SavedPlaylist]?
    @Published private(set) var manualLoad: ManualLoad?
    @Published private(set) var showPlaylists = false
    @Published private(set) var remote: RemoteState?
    /// Playlists sous contrôle parental déverrouillées pendant cette session.
    @Published private(set) var unlocked: Set<Int64> = []
    /// Thème : 0 comme l'Apple TV, 1 clair, 2 sombre (Réglages > Apparence).
    @Published var theme: Int = UserDefaults.standard.integer(forKey: "improvedtv.theme") {
        didSet { UserDefaults.standard.set(theme, forKey: "improvedtv.theme") }
    }

    var colorScheme: ColorScheme? {
        switch theme {
        case 1: return .light
        case 2: return .dark
        default: return nil
        }
    }
    private var watches: [WatchHandle] = []
    private static let backupKey = "improvedtv.backup.v1"

    init() {
        let remoteURL = Bundle.main.object(forInfoDictionaryKey: "ImprovedTVRemoteURL") as? String ?? ""
        core = AppleCore(databaseDirectory: AppleCore.companion.defaultDatabaseDirectory(), remoteBaseUrl: remoteURL)
        let core = self.core
        playback.subtitleStyle = { core.subtitleStyle() }
        playback.openSession = { try? await core.openLiveSession(url: $0) }
        watches.append(core.watchPlaylists { [weak self] list in
            self?.playlists = list
            self?.core.loadActiveIfIncomplete() // playlist ajoutée à distance : chargement bloquant
            self?.saveBackup()
        })
        watches.append(core.watchManualLoad { [weak self] load in
            self?.manualLoad = load
        })
        watches.append(core.watchShowPlaylists { [weak self] show in
            self?.showPlaylists = show.boolValue
        })
        watches.append(core.watchCatalogVersion { [weak self] version in
            self?.catalogVersion = version.int64Value
        })
        watches.append(core.watchRemote { [weak self] state in
            self?.remote = state
        })
        watches.append(core.playlistsUi.watchUnlocked { [weak self] ids in
            self?.unlocked = Set(ids.map { $0.int64Value })
        })
        core.startup(backupJson: UserDefaults.standard.string(forKey: Self.backupKey))
    }

    var activePlaylist: SavedPlaylist? { playlists?.first { $0.isActive } }

    /// Playlist active sous contrôle parental (déverrouillée ou non).
    var activeIsParental: Bool {
        guard let active = activePlaylist else { return false }
        return core.playlistsUi.rows().first { $0.id == active.id }?.protection == 2
    }

    /// Playlist active sous contrôle parental pas encore déverrouillée : rien n'est montré avant le code.
    var activeLocked: Bool {
        guard let active = activePlaylist else { return false }
        _ = unlocked // relu quand un code est saisi
        return core.playlistsUi.isLocked(playlistId: active.id)
    }

    func saveBackup() {
        UserDefaults.standard.set(core.exportBackup(), forKey: Self.backupKey)
    }
}
