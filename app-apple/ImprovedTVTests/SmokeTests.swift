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
}
