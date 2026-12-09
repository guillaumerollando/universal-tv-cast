import SwiftUI

// Le guide des programmes : « En ce moment » (liste des chaînes), « Programme de la chaîne » (Aujourd'hui / Demain /
// Hier), « En ce moment / Ensuite » de l'écran Lecture. Port de `ui/Guide.kt` et de `NowNext` (`ui/Zap.kt`).

/// Ce qui désigne une chaîne dans les guides des programmes.
struct GuideKey: Hashable, Identifiable {
    let name: String
    let country: String?
    let tvgId: String?
    var id: String { "\(name)|\(country ?? "")|\(tvgId ?? "")" }
}

enum GuideFormat {
    /// Pays du téléphone (« fr »).
    static var here: String { (Locale.current.region?.identifier ?? "").lowercased() }

    static let timeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateStyle = .none
        f.timeStyle = .short
        return f
    }()

    static func time(_ t: TimeInterval) -> String { timeFormatter.string(from: Date(timeIntervalSince1970: t)) }

    /// Écart en jours entre deux instants (0 : aujourd'hui, 1 : demain, -1 : hier).
    static func dayOffset(_ t: TimeInterval, _ now: TimeInterval) -> Int {
        let cal = Calendar.current
        let a = cal.startOfDay(for: Date(timeIntervalSince1970: t))
        let b = cal.startOfDay(for: Date(timeIntervalSince1970: now))
        return cal.dateComponents([.day], from: b, to: a).day ?? 0
    }

    private static let longDay: DateFormatter = {
        let f = DateFormatter()
        f.setLocalizedDateFormatFromTemplate("EEEEdMMMM")
        return f
    }()

    static func dayLabel(_ t: TimeInterval, _ now: TimeInterval) -> String {
        switch dayOffset(t, now) {
        case 0: return tr("epg_today")
        case 1: return tr("epg_tomorrow")
        case -1: return tr("epg_yesterday")
        default:
            let s = longDay.string(from: Date(timeIntervalSince1970: t))
            return s.prefix(1).uppercased() + s.dropFirst()
        }
    }
}

/// Progression du programme en cours, en fine barre ambrée (la même partout).
struct ChannelProgBar: View {
    let prog: Epg.Prog
    let now: TimeInterval

    var body: some View {
        let done = min(1, max(0, (now - prog.start) / max(1, prog.stop - prog.start)))
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Palette.surfaceHighest)
                Capsule().fill(Palette.amber).frame(width: g.size.width * done)
            }
        }
        .frame(height: 3)
        .accessibilityHidden(true)
    }
}

/// L'heure qui avance, une fois par minute (barres de progression, programme en cours).
struct MinuteClock<Content: View>: View {
    @ViewBuilder var content: (TimeInterval) -> Content
    var body: some View {
        TimelineView(.everyMinute) { tl in content(tl.date.timeIntervalSince1970) }
    }
}

/// « En ce moment » : chaque chaîne avec son programme en cours, sa progression et ce qui suit. Un appui lance la
/// chaîne ; l'icône à droite ouvre la grille de la chaîne. Seules les chaînes dont un guide connaît le programme.
struct NowOnList: View {
    let channels: [Iptv.Channel]
    let onPlay: (Iptv.Channel) -> Void
    let onHide: (Iptv.Channel) -> Void

    // Gardés d'une recherche à l'autre : pas de clignotement quand on tape.
    @State private var found: [String: (Epg.Prog, Epg.Prog?)] = [:]
    @State private var checked: Set<String> = []
    @State private var guideFor: Iptv.Channel?

    var body: some View {
        MinuteClock { now in
            let shown = shownChannels
            let waiting = channels.contains { !checked.contains($0.url) }
            Group {
                if shown.isEmpty && waiting {
                    ProgressView().tint(Palette.amber).frame(maxWidth: .infinity).padding(.top, 32)
                } else if shown.isEmpty {
                    Text(tr("epg_none")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(Metrics.edge)
                } else {
                    LazyVStack(spacing: 2) {
                        ForEach(shown) { ch in row(ch, now) }
                    }
                }
            }
            .task(id: "\(channels.count)|\(channels.first?.url ?? "")|\(Int(now / 60))") { await load() }
        }
        .sheet(item: $guideFor) { ch in
            ScheduleSheet(key: GuideKey(name: ch.name, country: ch.country ?? GuideFormat.here, tvgId: ch.tvgId), logo: ch.logo)
        }
    }

    private var shownChannels: [Iptv.Channel] {
        var seen = Set<String>()
        return channels.filter { found[$0.url] != nil && seen.insert(Epg.key($0.name)).inserted }
    }

    /// Au plus trois pays (un guide par pays, quelques Mo chacun) : ceux des premières chaînes.
    private func load() async {
        var countries: [String] = []
        for ch in channels {
            if Task.isCancelled { return }
            let cc = ch.country ?? GuideFormat.here
            if !countries.contains(cc) {
                if countries.count >= 3 { continue }
                countries.append(cc)
            }
            let nn = await Epg.shared.nowNext(ch.name, country: cc, tvgId: ch.tvgId)
            if let nn { found[ch.url] = nn } else { found[ch.url] = nil }
            checked.insert(ch.url)
        }
    }

    @ViewBuilder
    private func row(_ ch: Iptv.Channel, _ now: TimeInterval) -> some View {
        if let pair = found[ch.url] {
            let cur = pair.0
            let next = pair.1
            HStack(spacing: 14) {
                ChannelArt(name: ch.name, logo: ch.logo)
                    .frame(width: ChannelTiles.width, height: ChannelTiles.width * 10 / 16)
                    .clipShape(RoundedRectangle(cornerRadius: ChannelTiles.corner))
                VStack(alignment: .leading, spacing: 4) {
                    Text(cur.title).font(AppFont.titleSmall).lineLimit(1)
                    ChannelProgBar(prog: cur, now: now)
                    if let next {
                        Text(GuideFormat.time(next.start) + "  " + next.title).font(AppFont.bodySmall)
                            .foregroundStyle(Palette.muted).lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Button { guideFor = ch } label: {
                    Image(systemName: "calendar.day.timeline.left").font(.system(size: 18)).foregroundStyle(Palette.muted)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel(tr("epg_schedule"))
            }
            .padding(.leading, ChannelTiles.edge).padding(.vertical, 6).padding(.trailing, 4)
            .contentShape(RoundedRectangle(cornerRadius: Radius.card))
            .onTapGesture { onPlay(ch) }
            .accessibilityElement(children: .combine)
            .accessibilityLabel(ch.name + ", " + cur.title)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { onPlay(ch) }
            .accessibilityAction(named: tr("epg_schedule")) { guideFor = ch }
            .accessibilityAction(named: tr("iptv_hide")) { onHide(ch) }
            .contextMenu {
                Button { guideFor = ch } label: { Label(tr("epg_schedule"), systemImage: "calendar") }
                Button(role: .destructive) { onHide(ch) } label: { Label(tr("iptv_hide"), systemImage: "eye.slash") }
            }
        }
    }
}

/// Grille des programmes d'une chaîne, d'hier soir à demain, ouverte sur le programme en cours. Les programmes
/// passés sont estompés, celui en cours mis en avant avec sa progression.
struct ScheduleSheet: View {
    let key: GuideKey
    let logo: String?
    @State private var progs: [Epg.Prog]?

    private struct Day: Identifiable {
        let id: Int
        let start: TimeInterval
        var progs: [Epg.Prog]
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 14) {
                    ChannelArt(name: key.name, logo: logo, pad: ChannelTiles.smallPad)
                        .frame(width: 72, height: 45)
                        .clipShape(RoundedRectangle(cornerRadius: ChannelTiles.smallCorner))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(key.name).font(AppFont.titleLarge).displayTracking(22).lineLimit(1).accessibilityAddTraits(.isHeader)
                        Text(tr("epg_schedule")).font(AppFont.bodySmall).foregroundStyle(Palette.muted)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, Metrics.sheetEdge).padding(.bottom, 8)
                content
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(Palette.surfaceLow.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { CloseButton() }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(Palette.surfaceLow)
        .task(id: key) { progs = await Epg.shared.schedule(key.name, country: key.country, tvgId: key.tvgId) ?? [] }
    }

    @ViewBuilder
    private var content: some View {
        if let all = progs {
            if all.isEmpty {
                Text(tr("epg_none_channel")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                    .padding(.horizontal, Metrics.sheetEdge).padding(.top, 8)
            } else {
                MinuteClock { now in list(all, now) }
            }
        } else {
            ProgressView().tint(Palette.amber).frame(maxWidth: .infinity).padding(.top, 32)
        }
    }

    private func groupByDay(_ all: [Epg.Prog]) -> [Day] {
        let now = Date().timeIntervalSince1970
        var out: [Day] = []
        for p in all {
            let d = GuideFormat.dayOffset(p.start, now)
            if out.last?.id == d { out[out.count - 1].progs.append(p) } else { out.append(Day(id: d, start: p.start, progs: [p])) }
        }
        return out
    }

    private func list(_ all: [Epg.Prog], _ now: TimeInterval) -> some View {
        let days = groupByDay(all)
        // Ouvert sur le programme en cours, avec le précédent au-dessus.
        let idx = all.firstIndex { now >= $0.start && now < $0.stop }
        let anchor = idx.map { all[max(0, $0 - 1)] }
        return ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                    ForEach(days) { day in
                        Section {
                            ForEach(day.progs, id: \.self) { p in progRow(p, now).id(p) }
                        } header: {
                            // Le jour reste collé en haut tant qu'on fait défiler ses programmes.
                            Text(GuideFormat.dayLabel(day.start, now)).font(AppFont.titleSmall).foregroundStyle(Palette.amber)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.leading, 12).padding(.top, 10).padding(.bottom, 6)
                                .background(Palette.surfaceLow)
                                .accessibilityAddTraits(.isHeader)
                        }
                    }
                }
                .padding(.horizontal, 12).padding(.bottom, 24)
            }
            .onAppear { if let anchor { proxy.scrollTo(anchor, anchor: .top) } }
        }
    }

    private func progRow(_ r: Epg.Prog, _ now: TimeInterval) -> some View {
        let live = now >= r.start && now < r.stop
        let past = r.stop <= now
        return HStack(alignment: .top, spacing: 0) {
            Text(GuideFormat.time(r.start)).font(AppFont.labelLarge).foregroundStyle(live ? Palette.amber : Palette.muted)
                .frame(width: 60, alignment: .leading).padding(.top, 2)
            VStack(alignment: .leading, spacing: 4) {
                if live { Text(tr("epg_now").uppercased()).font(AppFont.labelSmall).foregroundStyle(Palette.amber) }
                Text(r.title).font(live ? AppFont.titleMedium : AppFont.bodyLarge).lineLimit(2)
                if live { ChannelProgBar(prog: r, now: now).padding(.top, 2) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 12).padding(.vertical, live ? 12 : 9)
        .background(live ? Palette.surfaceHigh : .clear, in: RoundedRectangle(cornerRadius: Radius.row))
        .opacity(past ? 0.45 : 1)
        .accessibilityElement(children: .combine)
    }
}

/// Bouton « Fermer » des fenêtres de chaînes.
struct CloseButton: View {
    @Environment(\.dismiss) private var dismiss
    var body: some View { Button(tr("action_close")) { dismiss() } }
}

/// « En ce moment » et « Ensuite » pour la chaîne en cours, d'après le guide des programmes que déclare la liste
/// importée. Rien n'est affiché si aucun guide ne connaît la chaîne. Un appui ouvre la grille de la chaîne
/// (pas dans la version réduite).
struct NowNext: View {
    let media: MediaItem
    var compact = false
    @ObservedObject private var store = IptvStore.shared
    @State private var nn: (Epg.Prog, Epg.Prog?)?
    @State private var source: GuideKey?
    @State private var guide = false
    @State private var forUrl: String?

    var body: some View {
        let ch = store.channel(for: media)
        let name = ch?.name ?? media.title
        let country = ch?.country ?? GuideFormat.here
        MinuteClock { now in
            // Un conteneur toujours présent (même vide) : sa tâche part même avant le premier programme trouvé.
            VStack(alignment: .leading, spacing: 0) {
                if let pair = nn {
                    let cur = pair.0
                    let next = pair.1
                    VStack(alignment: .leading, spacing: 2) {
                        if !compact {
                            HStack {
                                Text(tr("epg_now").uppercased()).font(AppFont.labelSmall).foregroundStyle(Palette.amber)
                                Spacer()
                                // Discret : dit qu'il y a une suite, sans ajouter de bouton.
                                Image(systemName: "calendar").font(.system(size: 12)).foregroundStyle(Palette.muted)
                            }
                        }
                        Text(cur.title).font(compact ? AppFont.titleSmall : AppFont.titleMedium).lineLimit(compact ? 1 : 2)
                        if !compact {
                            ChannelProgBar(prog: cur, now: now).padding(.vertical, 4)
                            if let next {
                                Text(tr("epg_next") + " · " + GuideFormat.time(next.start) + "  " + next.title)
                                    .font(AppFont.bodySmall).foregroundStyle(Palette.muted).lineLimit(1)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                    .onTapGesture { if !compact && source != nil { guide = true } }
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(compact ? [] : .isButton)
                }
            }
            .task(id: "\(media.url)|\(name)|\(Int(now / 60))") {
                // Chaque fiche de la chaîne (elle peut venir de plusieurs listes, chacune avec son guide) ; la première
                // qui répond. Remis à zéro à chaque changement de chaîne : jamais le programme de la chaîne d'avant.
                if forUrl != media.url { nn = nil; source = nil; forUrl = media.url }
                var cands: [GuideKey] = []
                var seen = Set<GuideKey>()
                let entries = await store.entries(url: media.url, name: name)
                for c in ([ch].compactMap { $0 } + entries) {
                    let k = GuideKey(name: c.name, country: c.country ?? country, tvgId: c.tvgId)
                    if seen.insert(k).inserted { cands.append(k) }
                }
                let last = GuideKey(name: name, country: country, tvgId: nil)
                if seen.insert(last).inserted { cands.append(last) }
                var hit: (GuideKey, (Epg.Prog, Epg.Prog?))?
                for k in cands {
                    if let r = await Epg.shared.nowNext(k.name, country: k.country, tvgId: k.tvgId) { hit = (k, r); break }
                }
                nn = hit?.1
                source = hit?.0
            }
        }
        .sheet(isPresented: $guide) {
            if let k = source { ScheduleSheet(key: k, logo: ch?.logo ?? media.image) }
        }
    }
}
