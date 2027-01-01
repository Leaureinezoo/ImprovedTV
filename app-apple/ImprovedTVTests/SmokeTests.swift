import AVFoundation
import ImprovedTVCore
import UIKit
import XCTest
@testable import ImprovedTV

/// Étape 1, tâche 1 : le cœur Kotlin est bien lié à l'app et appelable depuis Swift.
@MainActor
final class SmokeTests: XCTestCase {
    func testProbeRejectsEmptyAddress() async throws {
        let result = try await LiveProbe.shared.firstLiveUrl(address: "")
        XCTAssertTrue(result is ProbeResultFailed)
    }

    /// Étape 2 : MP4, MOV, M4V au lecteur d'Apple ; MKV, AVI et le reste au second lecteur (mpv).
    func testPlayerChoiceByFormat() {
        XCTAssertFalse(VodPlayerView.usesMpv(URL(string: "http://d.tld/movie/u/p/12.mp4")!))
        XCTAssertFalse(VodPlayerView.usesMpv(URL(string: "http://d.tld/movie/u/p/12.MOV")!))
        XCTAssertTrue(VodPlayerView.usesMpv(URL(string: "http://d.tld/movie/u/p/12.mkv")!))
        XCTAssertTrue(VodPlayerView.usesMpv(URL(string: "http://d.tld/series/u/p/7.avi")!))
    }

    func testClockText() {
        XCTAssertEqual(DurationText.clock(0), "0:00")
        XCTAssertEqual(DurationText.clock(2527), "42:07")
        XCTAssertEqual(DurationText.clock(3909), "1:05:09")
    }

    /// Sous-titres : couleurs pour mpv et absence de fond (contour à la place).
    func testSubtitleStylingForMpv() {
        let style = SubtitleStyle(size: 2, color: 1, background: 3, relativeSizePercent: 130, colorArgb: 0xFFFFE135, backgroundArgb: 0, hasBackground: false)
        XCTAssertEqual(SubtitleStyling.hex(0xAA000000), "#AA000000")
        let options = Dictionary(uniqueKeysWithValues: SubtitleStyling.mpvOptions(style))
        XCTAssertEqual(options["sub-scale"], "1.30")
        XCTAssertEqual(options["sub-color"], "#FFFFE135")
        XCTAssertEqual(options["sub-border-style"], "outline-and-shadow")
        XCTAssertEqual(SubtitleStyling.rules(style).count, 1)
    }

    /// Le fournisseur laisse jusqu'à 15 s entre deux mises à jour : ne pas rouvrir un flux sain.
    func testStallTimeoutOutlastsPlaylistGaps() {
        XCTAssertGreaterThan(Playback.stallTimeout, 15)
    }

    /// Seul le refus 509 veut dire « une autre lecture a pris la connexion » (texte relevé sur l'Apple TV).
    func testOnly509MeansUsedElsewhere() {
        XCTAssertTrue(CutJournal.usedElsewhere(comment: "The operation couldn’t be completed. (CoreMediaErrorDomain error -16846 - HTTP 509: (unhandled))"))
        XCTAssertFalse(CutJournal.usedElsewhere(comment: "HTTP 404: File Not Found"))
        XCTAssertFalse(CutJournal.usedElsewhere(comment: nil))
    }

    /// Une ouverture du direct = une seule session demandée au fournisseur.
    func testOpeningAChannelAsksForOneSession() async throws {
        let playback = Playback()
        var asked: [String] = []
        playback.openSession = { asked.append($0); return "http://127.0.0.1:9/session" }
        let channel = ChannelItem(
            id: 7, title: "TF1", quality: nil, logoUrl: nil, epgChannelId: nil, isFavorite: false,
            nowTitle: nil, nowStartEpochSeconds: nil, nowStopEpochSeconds: nil
        )
        playback.open(channel, url: URL(string: "http://127.0.0.1:9/live/u/p/7.m3u8")!)
        for _ in 0..<50 where playback.player.currentItem == nil { try await Task.sleep(for: .milliseconds(20)) }
        XCTAssertEqual(asked, ["http://127.0.0.1:9/live/u/p/7.m3u8"])
        XCTAssertEqual((playback.player.currentItem?.asset as? AVURLAsset)?.url.path, "/session")
        playback.stop()
    }

    /// L'économiseur d'écran reste bloqué tant qu'un lecteur joue, et seulement là.
    func testScreenStaysAwakeWhileAnyPlayerPlays() {
        let film = NSObject(), live = NSObject()
        ScreenAwake.set(true, for: film)
        ScreenAwake.set(true, for: live)
        ScreenAwake.set(false, for: film)
        XCTAssertTrue(UIApplication.shared.isIdleTimerDisabled)
        ScreenAwake.set(false, for: live)
        XCTAssertFalse(UIApplication.shared.isIdleTimerDisabled)
    }

    /// Le direct bloque la veille dès l'ouverture d'une chaîne et la rend à l'arrêt.
    func testLiveKeepsScreenAwakeUntilStopped() {
        let playback = Playback()
        let channel = ChannelItem(
            id: 7, title: "TF1", quality: nil, logoUrl: nil, epgChannelId: nil, isFavorite: false,
            nowTitle: nil, nowStartEpochSeconds: nil, nowStopEpochSeconds: nil
        )
        playback.open(channel, url: URL(string: "http://127.0.0.1:9/live/u/p/7.m3u8")!)
        XCTAssertTrue(UIApplication.shared.isIdleTimerDisabled)
        playback.stop()
        XCTAssertFalse(UIApplication.shared.isIdleTimerDisabled)
    }

    /// Journal des coupures : domaines et codes, jamais d'adresse (elle contient les identifiants).
    func testCutJournalHidesAddresses() {
        let cause = NSError(domain: "CoreMediaErrorDomain", code: -12888)
        let error = NSError(domain: "AVFoundationErrorDomain", code: -11800, userInfo: [
            NSUnderlyingErrorKey: cause, NSLocalizedDescriptionKey: "http://d.tld/live/user/pass/1.m3u8",
        ])
        XCTAssertEqual(CutJournal.text(error), "AVFoundationErrorDomain -11800 ← CoreMediaErrorDomain -12888")
        XCTAssertNil(CutJournal.text(nil))
        XCTAssertEqual(
            CutJournal.text(domain: "CoreMediaErrorDomain", status: -12888, comment: "Playlist unchanged http://d.tld/live/user/pass/1.m3u8"),
            "CoreMediaErrorDomain -12888 (Playlist unchanged)"
        )
    }
}
