import Testing

@testable import KV4PPersistence

@Suite struct ICloudAvailabilityTests {
    @Test func aBuildThatSaysNothingHasICloud() {
        #expect(ICloudAvailability(info: nil).isAvailable)
        #expect(ICloudAvailability(info: [:]).isAvailable)
        #expect(ICloudAvailability(info: ["KV4PICloud": "YES"]).isAvailable)
    }

    @Test func aSideloadedBuildHasNone() {
        #expect(!ICloudAvailability(info: ["KV4PICloud": "NO"]).isAvailable)
    }

    @Test func nothingOfICloudIsCreatedWithoutIt() {
        var created = 0
        let without = ICloudAvailability(info: ["KV4PICloud": "NO"])
        let nothing: Int? = without.ifAvailable {
            created += 1
            return created
        }
        #expect(nothing == nil)
        #expect(created == 0)
        #expect(ICloudAvailability(info: nil).ifAvailable { 7 } == 7)
    }

    @Test func memoriesSyncOnlyWithICloudAndTheUsersWish() {
        let with = ICloudAvailability(info: nil)
        let without = ICloudAvailability(info: ["KV4PICloud": "NO"])
        #expect(with.syncsMemories(userWants: true))
        #expect(!with.syncsMemories(userWants: false))
        #expect(!without.syncsMemories(userWants: true))
    }
}
