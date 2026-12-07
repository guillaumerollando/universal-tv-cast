import SwiftUI
import TVCastKit

/// Feuille « Télés sur ton Wi-Fi » : recherche, liste, ajout par adresse IP.
struct TvPicker: View {
    @EnvironmentObject var cast: CastController
    @Environment(\.dismiss) private var dismiss
    @State private var showIp = false
    @State private var ip = ""

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(cast.tvs) { tv in
                        Button {
                            cast.select(tv)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "tv").foregroundStyle(Palette.amber)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(tv.name).foregroundStyle(Palette.onSurface)
                                    Text(tv.awake ? [tr("tv_type_dlna"), tv.manufacturer].compactMap { $0 }.joined(separator: " · ")
                                         : tr("tv_asleep"))
                                        .font(.footnote).foregroundStyle(Palette.muted)
                                }
                                Spacer()
                                if cast.selected?.udn == tv.udn { Image(systemName: "checkmark").foregroundStyle(Palette.amber) }
                            }
                        }
                    }
                    if cast.searching {
                        HStack(spacing: 10) { ProgressView(); Text(tr("tv_searching")).foregroundStyle(Palette.muted) }
                    }
                }
                if !cast.searching && cast.tvs.isEmpty {
                    Section {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(tr("tv_none_title")).font(.headline)
                            Text(tr("tv_none_body")).font(.footnote).foregroundStyle(Palette.muted)
                        }
                    }
                }
                Section {
                    Button(tr("tv_search_again")) { cast.search() }.disabled(cast.searching)
                    Button(tr("tv_add_ip")) { showIp = true }
                }
            }
            .navigationTitle(tr("tv_sheet_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("action_close")) { dismiss() } }
            }
            .alert(tr("tv_add_ip"), isPresented: $showIp) {
                TextField(tr("tv_ip_label"), text: $ip).keyboardType(.decimalPad)
                Button(tr("action_cancel"), role: .cancel) {}
                Button(tr("action_add")) {
                    let value = ip
                    Task { if await cast.addByIp(value) { dismiss() } }
                }
            } message: {
                Text(tr("tv_ip_help"))
            }
            .onAppear { cast.search() }
        }
        .presentationDetents([.medium, .large])
    }
}
