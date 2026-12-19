import Foundation
import Mixpanel

/// What the Kotlin consumer calls on iOS: one instance of mixpanel-swift, started opted out or in.
@objcMembers public class MixpanelBridge: NSObject {
    private let instance: MixpanelInstance
    private let lock = NSLock()
    private var wantsOptedOut: Bool

    /// Starts the instance for `token`, sending to `serverUrl`, opted out when `optedOut`.
    public init(token: String, serverUrl: String, useIpForGeolocation: Bool, optedOut: Bool) {
        instance = Mixpanel.initialize(
            options: MixpanelOptions(
                token: token,
                optOutTrackingByDefault: optedOut,
                serverURL: serverUrl
            )
        )
        wantsOptedOut = optedOut
        super.init()
        instance.serverURL = serverUrl
        instance.useIPAddressForGeoLocation = useIpForGeolocation
        if optedOut {
            if !instance.hasOptedOutTracking() {
                instance.optOutTracking()
            }
        } else if instance.hasOptedOutTracking() {
            instance.optInTracking()
        }
    }

    public func track(event: String, properties: [String: Any]) {
        instance.track(event: event, properties: convert(properties))
    }

    public func identify(userId: String) {
        instance.identify(distinctId: userId)
    }

    public func reset() {
        instance.reset()
    }

    public func setUserProperties(_ properties: [String: Any]) {
        instance.people.set(properties: convert(properties))
    }

    /// Opts out once what is queued has been sent, or opts back in at once.
    public func setOptedOut(_ optedOut: Bool) {
        lock.lock()
        wantsOptedOut = optedOut
        lock.unlock()
        if optedOut {
            instance.flush { [weak self] in
                guard let self = self, self.stillWantsOptedOut(), !self.instance.hasOptedOutTracking() else { return }
                self.instance.optOutTracking()
            }
        } else if instance.hasOptedOutTracking() {
            instance.optInTracking()
        }
    }

    public func flush() {
        instance.flush()
    }

    private func stillWantsOptedOut() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return wantsOptedOut
    }

    private func convert(_ properties: [String: Any]) -> Properties {
        var converted = Properties()
        for (key, value) in properties {
            converted[key] = (value as? MixpanelType) ?? String(describing: value)
        }
        return converted
    }
}
