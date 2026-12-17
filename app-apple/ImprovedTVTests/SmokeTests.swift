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
}
