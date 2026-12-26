# Shared by the scripts that drive the iOS simulators: source it, do not run it.

# The UDID of the simulator of this name with the newest iOS, the one a destination by name would take; empty if none.
simulator() {
  xcrun simctl list devices available -j | jq -r --arg name "$1" '
    [.devices | to_entries[] | select(.key | test("SimRuntime\\.iOS-"))
      | (.key | capture("iOS-(?<major>[0-9]+)-(?<minor>[0-9]+)") | [(.major | tonumber), (.minor | tonumber)]) as $version
      | .value[] | select(.name == $name) | {udid, $version}]
    | sort_by(.version) | last | .udid // empty'
}
