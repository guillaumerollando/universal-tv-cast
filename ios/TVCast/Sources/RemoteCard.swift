import SwiftUI
import TVCastKit

/// Télécommande de la vidéo en cours sur la télé : titre, position, pause, arrêt, avance, volume.
struct RemoteCard: View {
    @EnvironmentObject var cast: CastController
    @State private var scrub: Double?

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let tv = cast.selected {
                Text(tr("player_on_tv", tv.name)).font(.footnote).foregroundStyle(Palette.teal)
            }
            Text(cast.nowTitle ?? "").font(.title3.weight(.semibold)).lineLimit(2)

            if cast.duration > 0 {
                VStack(spacing: 4) {
                    Slider(value: Binding(get: { scrub ?? cast.position }, set: { scrub = $0 }),
                           in: 0...max(cast.duration, 1)) { editing in
                        if !editing, let s = scrub { cast.seek(to: s); scrub = nil }
                    }
                    HStack {
                        Text(Dlna.hms(scrub ?? cast.position)); Spacer(); Text(Dlna.hms(cast.duration))
                    }
                    .font(.caption.monospacedDigit()).foregroundStyle(Palette.muted)
                }
            } else if cast.busy {
                ProgressView().frame(maxWidth: .infinity)
            }

            HStack(spacing: 28) {
                Button { cast.seek(to: max(0, cast.position - 10)) } label: { Image(systemName: "gobackward.10") }
                Button { cast.togglePause() } label: {
                    Image(systemName: cast.isPlaying ? "pause.circle.fill" : "play.circle.fill").font(.system(size: 52))
                }
                .accessibilityLabel(cast.isPlaying ? tr("action_pause") : tr("detail_play"))
                Button { cast.seek(to: cast.position + 30) } label: { Image(systemName: "goforward.30") }
            }
            .font(.title)
            .frame(maxWidth: .infinity)

            HStack {
                Button { cast.changeVolume(by: -2) } label: { Image(systemName: "speaker.minus") }
                Text("\(cast.volume)").font(.callout.monospacedDigit()).frame(minWidth: 36)
                Button { cast.changeVolume(by: 2) } label: { Image(systemName: "speaker.plus") }
                Spacer()
                Button(role: .destructive) { cast.stop() } label: { Label(tr("action_stop"), systemImage: "stop.fill") }
            }
            .font(.title3)
        }
        .padding(16)
        .background(Palette.surface, in: RoundedRectangle(cornerRadius: 18))
    }
}
