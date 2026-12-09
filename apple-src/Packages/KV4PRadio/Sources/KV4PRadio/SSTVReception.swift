import Foundation
import KV4PPersistence
@_exported import KV4PSSTV
import Observation

/// A received SSTV image, for a notification (ADR-0063).
public struct SSTVImageNotice: Equatable, Sendable {
    /// One for each image, so that notifications do not replace each other.
    public let id: String
    public let title: String
    public let text: String
}

/// The system's notifications; implemented in the app target.
@MainActor
public protocol SSTVImageNotifying {
    func deliver(_ notice: SSTVImageNotice)
}

/// SSTV in the app (ADR-0063): while the page is on, the receiver decodes the received audio; an image under way
/// shows as it builds up, a complete one goes into the gallery and, in the background, brings a notification.
@MainActor
@Observable
public final class SSTVReception {
    /// Days, with 0 for without limit, as for the APRS packets.
    public static let retentionOptions = [1, 7, 30, 0]

    /// The image under way, until it is complete.
    public private(set) var progress: SSTVProgress?
    /// The received images, newest first.
    public private(set) var items: [SSTVGalleryItem] = []
    /// Why the last image could not be kept or the gallery not read.
    public private(set) var storageProblem: String?

    /// The page is there and the receiver decodes; local to the device.
    public var isEnabled = true {
        didSet {
            receiver.isEnabled = isEnabled
            if !isEnabled { progress = nil }
            onSettingsChange()
        }
    }
    /// A complete image in the background brings a notification; local to the device.
    public var notifies = true {
        didSet { onSettingsChange() }
    }
    /// How long images stay, in days; 0 for without limit.
    public var retentionDays = 30 {
        didSet {
            prune()
            onSettingsChange()
        }
    }

    /// The receiver, as a sink of the received audio.
    let receiver: SSTVReceiver
    /// A gallery is there to keep images in.
    public var canStore: Bool { gallery != nil }
    /// Images are received and should bring notifications, which the app can show.
    var wantsNotifications: Bool { isEnabled && notifies && notifier != nil }

    /// The frequency the radio receives on, in MHz, kept with each image.
    var frequency: () -> Float? = { nil }
    /// The app is in front, where it shows no notification.
    var isAppActive: () -> Bool = { true }
    /// A setting changed, for the view model to save.
    var onSettingsChange: () -> Void = {}

    private let gallery: (any SSTVGalleryStoring)?
    private let notifier: (any SSTVImageNotifying)?
    private let now: () -> Date
    /// Where the receiver reports, in its order.
    private let events: AsyncStream<SSTVReceiver.Event>.Continuation
    private var listener: Task<Void, Never>?

    init(
        gallery: (any SSTVGalleryStoring)?,
        notifier: (any SSTVImageNotifying)?,
        now: @escaping () -> Date
    ) {
        self.gallery = gallery
        self.notifier = notifier
        self.now = now
        let (stream, continuation) = AsyncStream.makeStream(of: SSTVReceiver.Event.self)
        events = continuation
        receiver = SSTVReceiver { continuation.yield($0) }
        listener = Task { [weak self] in
            for await event in stream {
                self?.handle(event)
            }
        }
    }

    isolated deinit {
        listener?.cancel()
    }

    /// Reads the gallery, without the images older than the time to keep them.
    func load() {
        prune()
    }

    func handle(_ event: SSTVReceiver.Event) {
        switch event {
        case .progress(let progress):
            self.progress = progress
        case .completed(let image):
            progress = nil
            keep(image)
        }
    }

    public func delete(_ item: SSTVGalleryItem) {
        attempt { try $0.delete(item) }
    }

    public func deleteAll() {
        attempt { try $0.deleteAll() }
    }

    private func keep(_ image: SSTVImage) {
        let frequency = frequency()
        attempt { _ = try $0.save(image, date: now(), frequency: frequency) }
        guard notifies, !isAppActive(), let item = items.first else { return }
        let text = frequency.map { String(format: "%@ on %.3f MHz", image.mode, $0) } ?? image.mode
        notifier?.deliver(SSTVImageNotice(id: item.id, title: "SSTV image", text: text))
    }

    private func prune() {
        attempt { gallery in
            if retentionDays > 0 {
                try gallery.deleteOlder(than: now().addingTimeInterval(-Double(retentionDays) * 86_400))
            }
        }
    }

    /// Changes the gallery and reads it anew; a failure is kept to be shown.
    private func attempt(_ change: (any SSTVGalleryStoring) throws -> Void) {
        guard let gallery else { return }
        do {
            try change(gallery)
            items = try gallery.items()
            storageProblem = nil
        } catch {
            storageProblem = "The SSTV images could not be stored: \(error.localizedDescription)"
        }
    }
}

/// An SSTV image going out (ADR-0063, roadmap 6.2b).
public struct SSTVOutgoing: Equatable, Sendable {
    /// Tells two sendings of the same picture apart.
    let id: UUID
    public let image: SSTVImage
    /// How long it takes on air.
    public let seconds: Double

    init(image: SSTVImage, seconds: Double) {
        id = UUID()
        self.image = image
        self.seconds = seconds
    }
}
