import ImprovedTVCore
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
