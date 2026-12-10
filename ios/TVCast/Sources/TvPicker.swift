import SwiftUI
import TVCastKit

/// Fenêtre « Télés sur ton Wi-Fi » d'Android : chaque télé avec son type, la déconnexion, chercher à nouveau,
/// ajouter une télé par adresse IP. Revoit l'état des télés à chaque ouverture.
struct TvPicker: View {
    @EnvironmentObject var cast: CastController
    @Environment(\.dismiss) private var dismiss
    @State private var manual = false
    @State private var ip = ""
    @State private var adding = false

    private var ipOk: Bool { ip.trimmingCharacters(in: .whitespaces).range(of: #"^\d{1,3}(\.\d{1,3}){3}$"#, options: .regularExpression) != nil }

    var body: some View {
        AppSheet(title: tr("tv_sheet_title")) {
            // Télés reliées qui ont l'appli, en tête : elles lisent les vidéos elles-mêmes.
            LinkedTvPickerRows { _ in cast.chooseLinked(); dismiss() }
            if cast.tvs.isEmpty && PhoneLink.shared.linked.isEmpty {
                if cast.searching {
                    HStack(spacing: 12) { ProgressView(); Text(tr("tv_searching")).font(AppFont.bodyLarge).foregroundStyle(Palette.muted) }
                        .frame(maxWidth: .infinity).padding(.vertical, 24)
                } else {
                    EmptyState(icon: "wifi.exclamationmark", title: tr("tv_none_title"), text: tr("tv_none_body"), compact: true)
                        .padding(.vertical, 8)
                }
            }
            ForEach(cast.tvs) { tv in
                let selected = tv.id == cast.selected?.id && PhoneLink.shared.selectedId == nil
                Button {
                    cast.chooseTv(tv)
                    dismiss()
                } label: {
                    HStack(spacing: 16) {
                        Image(systemName: tv.kind == .cast ? "tv.and.mediabox" : "tv").font(.system(size: 20)).foregroundStyle(Palette.onSurface)
                            .frame(width: 24)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(tv.name).font(AppFont.bodyLarge).foregroundStyle(Palette.onSurface)
                            Text(subtitle(tv, selected: selected)).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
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
            VStack(spacing: Metrics.stack) {
                if let tv = cast.selected {
                    BigButton(text: tr("tv_disconnect", tv.name), icon: "link.badge.plus", kind: .outlined) {
                        cast.disconnect(); dismiss()
                    }
                }
                BigButton(text: tr(cast.searching ? "tv_searching" : "tv_search_again"), icon: "arrow.clockwise", kind: .tonal,
                          enabled: !cast.searching) { cast.search() }
                if !manual {
                    Button(tr("tv_add_ip")) { manual = true }.font(AppFont.labelLarge).frame(maxWidth: .infinity).padding(.vertical, 8)
                } else {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(tr("tv_ip_label")).font(AppFont.labelMedium).foregroundStyle(Palette.muted)
                        TextField("192.168.1.20", text: $ip)
                            .keyboardType(.decimalPad)
                            .font(AppFont.bodyLarge)
                            .padding(14)
                            .background(Palette.surfaceHigh, in: RoundedRectangle(cornerRadius: Radius.row))
                        Text(tr("tv_ip_help")).font(AppFont.bodySmall).foregroundStyle(Palette.muted)
                    }
                    BigButton(text: tr("action_add"), kind: .tonal, enabled: ipOk && !adding, loading: adding) {
                        adding = true
                        let value = ip
                        Task {
                            let ok = await cast.addByIp(value)
                            adding = false
                            if ok { dismiss() }
                        }
                    }
                    if let e = cast.error, !adding { Text(e).font(AppFont.bodyMedium).foregroundStyle(Palette.error) }
                }
            }
            .padding(.top, Metrics.chipGap)
        }
        .onAppear { cast.search() }
    }

    private func subtitle(_ tv: TvTarget, selected: Bool) -> String {
        let asleep = !tv.awake && !(selected && cast.active && !cast.onPhone)
        return [asleep ? tr("tv_asleep") : nil, tr(tv.kind == .cast ? "tv_type_cast" : "tv_type_dlna"),
                tv.model.flatMap { $0 == tv.name ? nil : $0 }].compactMap { $0 }.joined(separator: " · ")
    }
}
