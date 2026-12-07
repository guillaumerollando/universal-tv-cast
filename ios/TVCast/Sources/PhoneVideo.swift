import SwiftUI
import AVKit

/// Lecture sur le téléphone (pas de télé, ou envie de regarder ici), avec le lecteur d'Apple.
/// Les en-têtes du site passent par l'option AVURLAssetHTTPHeaderFieldsKey.
struct PhoneVideo: View {
    let url: String
    let headers: [String: String]
    @Environment(\.dismiss) private var dismiss
    @State private var player: AVPlayer?

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.black.ignoresSafeArea()
            if let player {
                VideoPlayer(player: player).ignoresSafeArea()
            }
            Button { dismiss() } label: {
                Image(systemName: "xmark").font(.title3.weight(.semibold)).padding(12)
                    .background(.ultraThinMaterial, in: Circle())
            }
            .padding(16)
            .accessibilityLabel(tr("action_close"))
        }
        .onAppear {
            guard player == nil, let u = URL(string: url) else { return }
            let asset = headers.isEmpty ? AVURLAsset(url: u) : AVURLAsset(url: u, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
            let p = AVPlayer(playerItem: AVPlayerItem(asset: asset))
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
            player = p
            p.play()
        }
        .onDisappear { player?.pause() }
    }
}
