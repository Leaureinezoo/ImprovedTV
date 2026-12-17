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
    private var watches: [WatchHandle] = []
    private static let backupKey = "improvedtv.backup.v1"

    init() {
        let remoteURL = Bundle.main.object(forInfoDictionaryKey: "ImprovedTVRemoteURL") as? String ?? ""
        core = AppleCore(databaseDirectory: AppleCore.companion.defaultDatabaseDirectory(), remoteBaseUrl: remoteURL)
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
        core.startup(backupJson: UserDefaults.standard.string(forKey: Self.backupKey))
    }

    var activePlaylist: SavedPlaylist? { playlists?.first { $0.isActive } }

    func saveBackup() {
        UserDefaults.standard.set(core.exportBackup(), forKey: Self.backupKey)
    }
}
