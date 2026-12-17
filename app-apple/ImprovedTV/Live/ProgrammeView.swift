import ImprovedTVCore
import SwiftUI

/// Programme d'une chaîne : de 2 h avant à 24 h après, découpé par jour ; guide court du fournisseur à défaut.
struct ProgrammeView: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    let channel: ChannelItem
    let onClose: () -> Void
    @State private var lines: [ProgrammeLine]?

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            Text("Programme · \(channel.title)").font(.title2.bold())
            if let lines {
                if lines.isEmpty {
                    Text("Pas de programme disponible pour cette chaîne.").foregroundStyle(.secondary)
                } else {
                    List {
                        ForEach(Self.days(lines)) { group in
                            Section(group.label) {
                                ForEach(group.lines, id: \.startEpochSeconds) { line in
                                    Button {} label: {
                                        HStack(alignment: .top, spacing: 20) {
                                            Text("\(TimeText.hours(line.startEpochSeconds))–\(TimeText.hours(line.stopEpochSeconds))")
                                                .monospacedDigit()
                                                .foregroundStyle(.secondary)
                                            VStack(alignment: .leading, spacing: 4) {
                                                Text(line.title)
                                                if let details = line.description_ { Text(details).font(.caption).foregroundStyle(.secondary).lineLimit(2) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                ProgressView()
            }
            Button("Fermer", action: onClose)
        }
        .padding(60)
        .task { lines = (try? await model.core.vod.programme(playlistId: playlistId, streamId: channel.id, epgChannelId: channel.epgChannelId)) ?? [] }
        .onExitCommand(perform: onClose)
    }

    /// Regroupe par jour : Hier, Aujourd'hui, Demain, puis la date.
    struct DayGroup: Identifiable {
        let label: String
        var lines: [ProgrammeLine]
        var id: String { label }
    }

    static func days(_ lines: [ProgrammeLine]) -> [DayGroup] {
        let calendar = Calendar.current
        var groups: [DayGroup] = []
        for line in lines {
            let date = Date(timeIntervalSince1970: TimeInterval(line.startEpochSeconds))
            let label: String
            if calendar.isDateInYesterday(date) { label = "Hier" }
            else if calendar.isDateInToday(date) { label = "Aujourd’hui" }
            else if calendar.isDateInTomorrow(date) { label = "Demain" }
            else { label = date.formatted(.dateTime.weekday(.wide).day().month(.wide).locale(Locale(identifier: "fr_FR"))) }
            if groups.last?.label == label { groups[groups.count - 1].lines.append(line) } else { groups.append(DayGroup(label: label, lines: [line])) }
        }
        return groups
    }
}
