import KV4PRadio
import UserNotifications

/// A local notification for an APRS message, which opens its chat when tapped, or for a received SSTV image, which
/// opens the SSTV page. In front, the delegate shows none, and the view model does not ask then either.
struct SystemMessageNotifier: APRSMessageNotifying, SSTVImageNotifying {
    let diagnostics: DiagnosticLog

    func deliver(_ notice: APRSMessageNotice) {
        let content = UNMutableNotificationContent()
        content.title = notice.title
        content.body = notice.text
        content.sound = .default
        content.userInfo = [NotificationOpener.peerKey: notice.peer]
        add(UNNotificationRequest(identifier: "aprs-message-\(notice.id)", content: content, trigger: nil))
    }

    func deliver(_ notice: SSTVImageNotice) {
        let content = UNMutableNotificationContent()
        content.title = notice.title
        content.body = notice.text
        content.sound = .default
        content.userInfo = [NotificationOpener.sstvKey: true]
        add(UNNotificationRequest(identifier: "sstv-image-\(notice.id)", content: content, trigger: nil))
    }

    private func add(_ request: UNNotificationRequest) {
        UNUserNotificationCenter.current().add(request) { [diagnostics] error in
            if let error {
                diagnostics.log(.error, .app, "Notification: \(DiagnosticLog.describe(error))")
            }
        }
    }
}
