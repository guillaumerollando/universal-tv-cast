import SwiftUI
import TVCastKit

/// « Relier une télé » (écran `ui/LinkTv.kt` d'Android) : les télés qui ont l'appli apparaissent seules (même Wi-Fi) ;
/// on en touche une, on tape le code à 4 chiffres qu'elle affiche. Les télés reliées s'oublient d'un bouton.
struct LinkTvSheet: View {
    @ObservedObject private var link = PhoneLink.shared
    @State private var chosen: LinkTvFound?
    @State private var code = ""
    @State private var busy = false
    @State private var result: String?
    @FocusState private var codeFocused: Bool

    private var others: [LinkTvFound] { link.found.filter { f in !link.linked.contains { $0.id == f.id } } }

    var body: some View {
        AppSheet(title: tr("link_tv_title")) {
            Text(tr("link_tv_hint")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)

            if !link.linked.isEmpty {
                Text(tr("link_tv_linked")).font(AppFont.titleSmall).foregroundStyle(Palette.onSurface)
                    .padding(.top, 8).accessibilityAddTraits(.isHeader)
                ForEach(link.linked) { tv in
                    HStack(spacing: 16) {
                        Image(systemName: "tv").font(.system(size: 20)).foregroundStyle(Palette.amber).frame(width: 24)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(tv.name).font(AppFont.bodyLarge).foregroundStyle(Palette.onSurface)
                            Text(tr(link.isVisible(tv.id) ? "tv_type_app" : "tv_asleep"))
                                .font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                        }
                        Spacer()
                        Button(tr("tv_forget")) { link.forget(tv.id) }.font(AppFont.labelLarge)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .background(Palette.surface, in: RoundedRectangle(cornerRadius: Radius.row))
                }
            }

            if others.isEmpty {
                HStack(spacing: 12) {
                    ProgressView()
                    Text(tr("link_tv_searching")).font(AppFont.bodyLarge).foregroundStyle(Palette.muted)
                }
                .frame(maxWidth: .infinity).padding(.vertical, 24)
            }
            ForEach(others) { tv in
                let isChosen = tv.id == chosen?.id
                Button {
                    chosen = tv
                    code = ""
                    result = nil
                    codeFocused = true
                } label: {
                    HStack(spacing: 16) {
                        Image(systemName: "tv").font(.system(size: 20)).foregroundStyle(Palette.onSurface).frame(width: 24)
                        Text(tv.name).font(AppFont.bodyLarge).foregroundStyle(Palette.onSurface)
                        Spacer()
                        Image(systemName: isChosen ? "largecircle.fill.circle" : "circle").font(.system(size: 22))
                            .foregroundStyle(isChosen ? Palette.amber : Palette.muted)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .background(Palette.surface, in: RoundedRectangle(cornerRadius: Radius.row))
                }
                .buttonStyle(PressStyle())
                .accessibilityAddTraits(isChosen ? .isSelected : [])
            }

            if let tv = chosen {
                VStack(alignment: .leading, spacing: 4) {
                    Text(tr("link_tv_code")).font(AppFont.labelMedium).foregroundStyle(Palette.muted)
                    TextField("0000", text: Binding(get: { code }, set: { v in code = String(v.filter { $0.isASCII && $0.isNumber }.prefix(4)) }))
                        .keyboardType(.numberPad)
                        .textContentType(.oneTimeCode)
                        .focused($codeFocused)
                        .font(AppFont.bodyLarge)
                        .padding(14)
                        .background(Palette.surfaceHigh, in: RoundedRectangle(cornerRadius: Radius.row))
                }
                .padding(.top, Metrics.chipGap)
                BigButton(text: tr("link_tv_title"), icon: "link", enabled: code.count == 4 && !busy, loading: busy) {
                    pair(tv)
                }
            }

            if let result {
                Text(result).font(AppFont.bodyMedium).foregroundStyle(Palette.amber).padding(.top, 4)
            }
        }
        .onAppear { link.discover(true) }
        .onDisappear { link.discover(false) }
    }

    private func pair(_ tv: LinkTvFound) {
        busy = true
        codeFocused = false
        let typed = code
        Task {
            let r = await link.pair(tv, code: typed)
            switch r {
            case .ok:
                result = tr("link_tv_ok", link.linked.first(where: { $0.id == tv.id })?.name ?? tv.name)
                chosen = nil
                code = ""
            case .unreachable: result = tr("link_tv_unreachable")
            case .wrongCode, .closed: result = tr("link_tv_wrong")
            }
            busy = false
        }
    }
}

/// Rangée « Relier une télé » des réglages (sous-titre « Pour l'appli de ta télé Android ou Google TV »).
struct LinkTvSettingsRow: View {
    @ObservedObject private var link = PhoneLink.shared
    @State private var open = false

    var body: some View {
        Button { open = true } label: {
            SettingRow(icon: "link", title: tr("link_tv_title"), sub: sub) {
                Image(systemName: "chevron.right").foregroundStyle(Palette.muted)
            }
        }
        .buttonStyle(.plain)
        .sheet(isPresented: $open) { LinkTvSheet() }
    }

    private var sub: String {
        link.linked.isEmpty ? tr("link_tv_sub") : link.linked.map(\.name).joined(separator: " · ")
    }
}

/// Télés reliées, en tête de la fenêtre « Télés sur ton Wi-Fi » (TvPicker) : la vidéo part dans l'appli de la télé.
/// [onChoose] : la télé reliée vient d'être choisie (le contrôleur lâche alors la télé DLNA / Cast choisie).
struct LinkedTvPickerRows: View {
    @ObservedObject private var link = PhoneLink.shared
    private let onChoose: (LinkedTv) -> Void

    init(onChoose: @escaping (LinkedTv) -> Void = { _ in }) { self.onChoose = onChoose }

    var body: some View {
        ForEach(link.linked) { tv in
            let selected = tv.id == link.selectedId
            Button {
                link.select(tv.id)
                onChoose(tv)
            } label: {
                HStack(spacing: 16) {
                    Image(systemName: "tv").font(.system(size: 20)).foregroundStyle(Palette.onSurface).frame(width: 24)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(tv.name).font(AppFont.bodyLarge).foregroundStyle(Palette.onSurface)
                        Text(link.isVisible(tv.id) ? tr("tv_type_app") : [tr("tv_asleep"), tr("tv_type_app")].joined(separator: " · "))
                            .font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                    }
                    Spacer()
                    Image(systemName: selected ? "largecircle.fill.circle" : "circle").font(.system(size: 22))
                        .foregroundStyle(selected ? Palette.amber : Palette.muted)
                }
                .padding(.horizontal, 16).padding(.vertical, 12)
                .background(Palette.surface, in: RoundedRectangle(cornerRadius: Radius.row))
            }
            .buttonStyle(PressStyle())
            .accessibilityAddTraits(selected ? .isSelected : [])
        }
    }
}
