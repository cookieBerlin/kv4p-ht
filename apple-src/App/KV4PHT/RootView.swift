import KV4PRadio
import SwiftUI

/// The main window, structured like the Android app (ADR-0040): the header on top, the memories and APRS below, PTT
/// in reach and the settings on their own screen. With room for it, the memories and APRS stand side by side;
/// otherwise they and the settings are pages to swipe between.
struct RootView: View {
    let model: RadioViewModel
    @State private var isReporting = false
    /// The section of this build, offered once after an update (ADR-0069).
    @State private var whatsNew: Changelog.Release?
    @State private var hasCheckedWhatsNew = false
    #if os(iOS)
        /// The settings opened and the pages within them, of both layouts: a foldable iPhone changes between them while
        /// the app runs, and the one that follows shows what the other showed (`handOver`).
        @State private var settingsPath: [SettingsDestination] = []
        @AppStorage(CompactPage.storageKey) private var compactPage = CompactPage.memories
        @AppStorage(SidePane.showsMapKey) private var sideShowsMap = false
        @AppStorage(SidePane.showsSSTVKey) private var sideShowsSSTV = false
    #endif
    @Environment(\.scenePhase) private var scenePhase
    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
    #else
        @Environment(\.openSettings) private var openSettings
    #endif

    var body: some View {
        content
            .readsVerticalBarEdge()
            #if os(iOS)
                .onChange(of: sizeClass) { old, new in handOver(from: old, to: new) }
            #endif
            .alert(
                "Radio problem",
                isPresented: Binding(
                    get: { model.alertMessage != nil },
                    set: { if !$0 { model.dismissAlert() } }
                )
            ) {
                Button("OK", role: .cancel) {}
                #if os(macOS)
                    if model.offersFirmwareSettings {
                        Button("Open Settings") {
                            model.requestFirmwareSettings()
                            openSettings()
                        }
                    }
                #endif
            } message: {
                Text(model.alertMessage ?? "")
            }
            .alert(
                "The app has crashed",
                isPresented: Binding(
                    get: { model.offersCrashReport },
                    set: { if !$0 { model.dismissCrashOffer() } }
                )
            ) {
                Button("Report…") { isReporting = true }
                Button("Not now", role: .cancel) {}
            } message: {
                Text("A report helps to find the cause. You see it first, and nothing is sent without you.")
            }
            .sheet(isPresented: $isReporting) { ProblemReportSheet(model: model) }
            .onAppear {
                Composition.firstFrameShown()
                model.refreshConnections()
            }
            .onChange(of: scenePhase, initial: true) {
                #if os(iOS)
                    model.isAppActive = scenePhase == .active
                #endif
                if scenePhase == .active {
                    model.refreshPermissions()  // the user may return from the system settings
                    model.startBluetoothScan()
                } else {
                    model.stopBluetoothScan()
                    model.flushSettingsSync()
                }
            }
            #if os(macOS)
                // The scene stays active behind another app here, where a window is still on screen.
                .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in
                    model.isAppActive = true
                }
                .onReceive(NotificationCenter.default.publisher(for: NSApplication.didResignActiveNotification)) { _ in
                    model.isAppActive = false
                }
            #endif
            .task {
                await model.loadMemories()
                await model.connectAtStart()
            }
            .sheet(isPresented: .constant(model.isStationSetupPending)) { StationSetupView(model: model) }
            .sheet(
                isPresented: Binding(
                    get: { whatsNew != nil && !model.isStationSetupPending },
                    set: { if !$0 { whatsNew = nil } }
                )
            ) {
                if let whatsNew { WhatsNewView(release: whatsNew) }
            }
            .onAppear {
                // At the first start of a new build only; the station setup comes first.
                if !hasCheckedWhatsNew {
                    hasCheckedWhatsNew = true
                    whatsNew = BundledChangelog.offerAtStart(defaults: Composition.viewDefaults)
                }
            }
    }

    @ViewBuilder private var content: some View {
        #if os(iOS)
            if sizeClass == .compact {
                CompactScreen(model: model, settingsPath: $settingsPath)
            } else {
                NavigationStack(path: $settingsPath) {
                    sideBySide.mainChrome(model, title: AboutInfo.appName, settingsPath: $settingsPath)
                        .settingsDestinations(model)
                }
            }
        #else
            sideBySide.mainChrome(model, title: AboutInfo.appName).frame(minWidth: 720, minHeight: 600)
                .transmitKeys(model)
        #endif
    }

    #if os(iOS)
        /// The layout that follows shows what the other showed: the settings that were open, and the page beside the
        /// memories. The wide layout puts the settings on top of the main screen, the compact one makes them a page.
        private func handOver(from old: UserInterfaceSizeClass?, to new: UserInterfaceSizeClass?) {
            if new == .compact, old != .compact {
                guard !settingsPath.isEmpty else {
                    // The settings were closed in the wide layout.
                    if compactPage == .settings { compactPage = .memories }
                    return
                }
                compactPage = .settings
                if settingsPath.first == .overview { settingsPath.removeFirst() }
            } else if new != .compact, old == .compact {
                switch compactPage {
                case .settings: settingsPath.insert(.overview, at: 0)
                case .map:
                    sideShowsMap = true
                    sideShowsSSTV = false
                case .sstv: sideShowsSSTV = true
                case .packets, .chats:
                    sideShowsMap = false
                    sideShowsSSTV = false
                case .memories: break
                }
            }
        }
    #endif

    /// The memories with the header and PTT in a column of a fixed width, and beside it, from the top to the bottom, the
    /// packets, the chats, the map or SSTV (ADR-0074). Without any of them, the column takes the whole width.
    private var sideBySide: some View {
        HStack(spacing: 0) {
            if model.isAPRSEnabled || model.isMapEnabled || model.sstv.isEnabled {
                memoriesColumn.frame(width: MainColumn.width)
                Divider()
                SidePane(model: model).frame(minWidth: 320)
            } else {
                memoriesColumn
            }
        }
    }

    private var memoriesColumn: some View {
        MainColumn(model: model)
    }
}

/// Beside the memories of a wide window: the packets, the chats, the map or SSTV, of those that are on.
struct SidePane: View {
    @Bindable var model: RadioViewModel
    static let showsMapKey = "sideShowsMap"
    static let showsSSTVKey = "sideShowsSSTV"
    /// The map is shown rather than APRS, also after a restart.
    @AppStorage(showsMapKey) private var showsMap = false
    /// SSTV is shown rather than APRS and the map, also after a restart.
    @AppStorage(showsSSTVKey) private var showsSSTV = false

    private enum Part: Hashable {
        case aprs(APRSPage), map, sstv
    }

    var body: some View {
        VStack(spacing: 0) {
            // With only one part on, it has the side to itself.
            if options.count > 1 {
                SlidingSwitch("Show", selection: part, options: options, showsTitles: true)
                    .frame(maxWidth: .infinity)
                    .padding(.horizontal)
                    .padding(.top, 6)
            }
            switch shown {
            case .sstv: SSTVPage(model: model)
            case .map: MapPage(model: model)
            case .aprs: APRSView(model: model)
            }
        }
        // A reply or a chat asked for elsewhere brings APRS back.
        .onChange(of: model.aprsReplyCount) { showAPRS() }
        .onChange(of: model.chatRequestCount) { showAPRS() }
        .onChange(of: model.packetsRequestCount) { showAPRS() }
        .onChange(of: model.aprsPage) { showAPRS() }
        .onChange(of: model.sstvRequestCount) { showsSSTV = true }
    }

    private var options: [SlidingSwitch<Part>.Option] {
        var options: [SlidingSwitch<Part>.Option] = []
        if model.isAPRSEnabled {
            options.append(.init(value: .aprs(.packets), title: "Packets", symbol: PageSymbol.packets))
            options.append(
                .init(value: .aprs(.chats), title: "Chats", symbol: PageSymbol.chats, count: model.newAPRSMessages)
            )
        }
        if model.isMapEnabled {
            options.append(.init(value: .map, title: "Map", symbol: PageSymbol.map))
        }
        if model.sstv.isEnabled {
            options.append(.init(value: .sstv, title: "SSTV", symbol: PageSymbol.sstv))
        }
        return options
    }

    private func showAPRS() {
        showsMap = false
        showsSSTV = false
    }

    /// What was chosen, if it is on; otherwise APRS, the map or SSTV, in that order.
    private var shown: Part {
        if model.sstv.isEnabled, showsSSTV || !model.isAPRSEnabled && !model.isMapEnabled { return .sstv }
        if model.isMapEnabled, showsMap || !model.isAPRSEnabled { return .map }
        return .aprs(model.aprsPage)
    }

    private var part: Binding<Part> {
        Binding(
            get: { shown },
            set: { part in
                switch part {
                case .sstv: showsSSTV = true
                case .map:
                    showsMap = true
                    showsSSTV = false
                case .aprs(let page):
                    showAPRS()
                    model.aprsPage = page
                }
            }
        )
    }
}

/// The symbol of each page, the same in the page bar of a phone and in the switch beside the memories.
enum PageSymbol {
    static let memories = "list.bullet"
    static let packets = "point.3.connected.trianglepath.dotted"
    static let chats = "bubble.left.and.bubble.right"
    static let map = "map"
    static let sstv = "photo.tv"
    static let settings = "gearshape"
}

#if os(iOS)
    /// The pages of the compact layout, in their order.
    enum CompactPage: String, CaseIterable, Identifiable {
        case memories, packets, chats, map, sstv, settings

        /// Where the page shown last is kept.
        static let storageKey = "mainPage"

        var id: Self { self }

        var title: String {
            switch self {
            case .memories: "Memories"
            case .packets: "Packets"
            case .chats: "Chats"
            case .map: "Map"
            case .sstv: "SSTV"
            case .settings: "Settings"
            }
        }

        var symbol: String {
            switch self {
            case .memories: PageSymbol.memories
            case .packets: PageSymbol.packets
            case .chats: PageSymbol.chats
            case .map: PageSymbol.map
            case .sstv: PageSymbol.sstv
            case .settings: PageSymbol.settings
            }
        }

        /// What the APRS page of a wider screen would show.
        var aprsPage: APRSPage? {
            switch self {
            case .packets: .packets
            case .chats: .chats
            case .memories, .map, .sstv, .settings: nil
            }
        }
    }

    /// iPhone and narrow iPad windows: one page each for the memories, the APRS packets, the chats and the settings, in a
    /// ring, so that a swipe goes from the memories straight to the settings and back. The header and PTT stay outside
    /// the pages, so that a moving finger on PTT does not change the page and end the transmission.
    private struct CompactScreen: View {
        /// A place in the row of pages: a scroll view does not close into a ring, so a copy of the last page stands
        /// before the first and a copy of the first after the last; a swipe that ends on a copy jumps to the page.
        private enum Slot: Hashable {
            case page(Page)
            case copyBefore, copyAfter

            var page: Page {
                switch self {
                case .page(let page): page
                case .copyBefore: .settings
                case .copyAfter: .memories
                }
            }
        }

        private typealias Page = CompactPage

        let model: RadioViewModel
        /// The page shown last, also after a restart.
        @AppStorage(CompactPage.storageKey) private var page = Page.memories
        /// Where the scroll view stands, which follows `page` and leads it when swiped.
        @State private var shownSlot: Slot?
        /// The bars below the pages make way for the keyboard, so that the line to write stays above it.
        @State private var isKeyboardShown = false
        /// The pages opened in the settings, below their list. While one is open, a swipe goes back to the list rather
        /// than to another page. `RootView` keeps them, for the wide layout to take them over.
        @Binding var settingsPath: [SettingsDestination]
        /// The sides of the screen that are not free, such as the strip below the status bar at the side of a foldable
        /// iPhone; the page bar stands there.
        @State private var sideInsets = EdgeInsets()
        /// The map is built once it is near: MapKit took seconds of a cold start, before any page showed, also where
        /// the map stays out of sight.
        @State private var isMapBuilt = false
        /// The side where the system puts vertical bars, if it does: the page bar then stands there (ADR-0071).
        @Environment(\.verticalBarEdge) private var barEdge
        /// Compact on an iPhone in landscape, where the height is short.
        @Environment(\.verticalSizeClass) private var verticalSizeClass
        @Environment(\.scenePhase) private var scenePhase

        /// One page over the full width; all are there at once, so each is told whether it is the one shown.
        private func pageView(_ item: Page, @ViewBuilder content: () -> some View) -> some View {
            content()
                // Scrolling within a page stays, also while the pages do not move.
                .environment(\.isScrollEnabled, true)
                .containerRelativeFrame(.horizontal)
                .environment(\.isPageOnScreen, page == item)
                // The pages beside it are out of sight: VoiceOver does not reach them, and neither do the queries of
                // the UI tests and the accessibility audit, which otherwise ask every page each time.
                .accessibilityHidden(page != item)
                .id(Slot.page(item))
        }

        /// A copy shows the page while a swipe passes it; it is there to look at only.
        private func copyView(_ slot: Slot, @ViewBuilder content: () -> some View) -> some View {
            content()
                .containerRelativeFrame(.horizontal)
                .environment(\.isPageOnScreen, false)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
                .id(slot)
        }

        var body: some View {
            VStack(spacing: 0) {
                // The header belongs to the memories; the other pages reach to the top (ADR-0074). It stands outside the
                // pages, so that it stays in place while they move.
                if page == .memories {
                    RadioHeader(model: model)
                    Divider()
                }
                // A scroll view rather than a paged `TabView`: that one wraps each page in a controller of its own, and
                // UIKit stops the app when the navigation stack of the settings sits in one while a page changes.
                ScrollView(.horizontal) {
                    HStack(spacing: 0) {
                        copyView(.copyBefore) { NavigationStack { SettingsView(model: model) } }
                        pageView(.memories) { MemoriesView(model: model) }
                        if model.isAPRSEnabled {
                            pageView(.packets) { APRSView(model: model, page: .packets) }
                            pageView(.chats) { APRSView(model: model, page: .chats) }
                        }
                        if model.isMapEnabled {
                            pageView(.map) {
                                if isMapBuilt {
                                    MapPage(model: model)
                                } else {
                                    Color.clear
                                }
                            }
                        }
                        if model.sstv.isEnabled {
                            pageView(.sstv) { SSTVPage(model: model) }
                        }
                        pageView(.settings) {
                            NavigationStack(path: $settingsPath) {
                                SettingsView(model: model).settingsDestinations(model)
                            }
                        }
                        copyView(.copyAfter) { MemoriesView(model: model) }
                    }
                    .scrollTargetLayout()
                }
                // Aligned to the pages rather than paged by the width of the scroll view: that one reaches into the
                // sides of the screen that are not free, in landscape on an iPhone with a notch, and each page then
                // stood further off than the one before it.
                .scrollTargetBehavior(.viewAligned(limitBehavior: .alwaysByOne))
                .scrollIndicators(.hidden)
                // The scroll view draws into the sides of the screen that are not free, such as the status bar that a
                // foldable iPhone shows at the side, where the next page would show.
                .clipped()
                // On a page of the settings, a swipe goes back to their list.
                .scrollDisabled(page == .settings && !settingsPath.isEmpty)
                .scrollPosition(id: $shownSlot)
                .onAppear {
                    showMemoriesIfHidden()
                    shownSlot = .page(page)
                }
                .onChange(of: pages) {
                    showMemoriesIfHidden()
                    // The pages before it come or go, and the scroll view stays where it was, on another page.
                    returnToPage()
                }
                // The pages get wider or narrower when the iPhone turns, and the scroll view keeps its offset, which
                // then lies on another page.
                .onGeometryChange(for: CGFloat.self) { (proxy: GeometryProxy) in
                    proxy.size.width
                } action: { (_: CGFloat) in
                    returnToPage()
                }
                .onChange(of: shownSlot) {
                    if let shownSlot, shownSlot.page != page { page = shownSlot.page }
                }
                .onChange(of: page) {
                    if shownSlot?.page != page { withAnimation { shownSlot = .page(page) } }
                }
                .onScrollPhaseChange { _, phase in
                    if phase == .idle, let shownSlot, shownSlot != .page(shownSlot.page) {
                        var jump = Transaction()
                        jump.disablesAnimations = true
                        withTransaction(jump) { self.shownSlot = .page(shownSlot.page) }
                    }
                }
                .onChange(of: model.aprsReplyCount) { withAnimation { page = .packets } }
                .onChange(of: model.chatRequestCount) { withAnimation { page = .chats } }
                .onChange(of: model.packetsRequestCount) { withAnimation { page = .packets } }
                .onChange(of: model.sstvRequestCount) { withAnimation { page = .sstv } }
                // A message of a chat in the packets opens the chat.
                .onChange(of: model.aprsPage) {
                    if page.aprsPage != nil, model.aprsPage == .chats { withAnimation { page = .chats } }
                }
                .onChange(of: page, initial: true) { buildMapIfNear() }
                .onChange(of: pages) { buildMapIfNear() }
                .onChange(of: page, initial: true) {
                    if let aprsPage = page.aprsPage { model.aprsPage = aprsPage }
                    updateAPRSVisibility()
                }
                .onChange(of: scenePhase) { updateAPRSVisibility() }
                // A text field on a page that is swiped away keeps the keyboard otherwise, with no way to close it.
                .onChange(of: page) { dismissKeyboard() }
                if !isKeyboardShown {
                    if page == .settings {
                        // The settings show the state of the connection themselves.
                        NoticeBanner(model: model)
                    } else {
                        // The memories offer the connection where PTT stands; the other pages show its status (ADR-0075).
                        BottomBar(model: model, showsPTT: page == .memories)
                    }
                    if barEdge == nil, !isLandscape {
                        pageBar(.horizontal)
                            .padding(.top, 4)
                            .background(Color.opaqueBar)
                    }
                }
            }
            // In landscape, the height is short: the page bar stands at the side, within the free part of the screen,
            // so that a notch on either side stays clear of it; its background reaches to the edge (ADR-0080).
            .safeAreaInset(edge: .trailing, spacing: 0) {
                if isLandscape {
                    pageBar(.vertical)
                        .frame(width: 60)
                        .frame(maxHeight: .infinity)
                        .background(Color.opaqueBar.ignoresSafeArea())
                }
            }
            .observesKeyboard($isKeyboardShown)
            .onGeometryChange(for: EdgeInsets.self, of: \.safeAreaInsets) { sideInsets = $0 }
            // The strip of the page bar at the side is a bar, and so is the edge below the pages.
            .background {
                if barEdge != nil { Color.opaqueBar.ignoresSafeArea() }
            }
            // Below the status bar at the side, where a system tab bar would stand; it takes no height from the pages.
            .overlay(alignment: barEdge == .leading ? .bottomLeading : .bottomTrailing) {
                if let barEdge {
                    pageBar(.vertical)
                        .frame(width: barEdge == .leading ? sideInsets.leading : sideInsets.trailing)
                        .ignoresSafeArea(.container, edges: barEdge == .leading ? .leading : .trailing)
                }
            }
        }

        /// Puts the scroll view back on the page, without moving, once the pages are laid out anew; unset first, as the
        /// same value moves nothing.
        private func returnToPage() {
            shownSlot = nil
            Task {
                var jump = Transaction()
                jump.disablesAnimations = true
                withTransaction(jump) { shownSlot = .page(page) }
            }
        }

        /// An iPhone in landscape, where the system puts no vertical bars; the page bar then stands at the side.
        private var isLandscape: Bool {
            barEdge == nil && verticalSizeClass == .compact
        }

        /// The pages there are: without APRS, its two go, and the map without the map.
        /// The map is built when it shows or a swipe away; then it stays.
        private func buildMapIfNear() {
            guard !isMapBuilt, let map = pages.firstIndex(of: .map), let shown = pages.firstIndex(of: page) else {
                return
            }
            let distance = abs(map - shown)
            // The pages form a ring, so the first and the last are neighbours.
            if min(distance, pages.count - distance) <= 1 {
                isMapBuilt = true
            }
        }

        private var pages: [Page] {
            Page.allCases.filter {
                switch $0 {
                case .packets, .chats: model.isAPRSEnabled
                case .map: model.isMapEnabled
                case .sstv: model.sstv.isEnabled
                case .memories, .settings: true
                }
            }
        }

        /// The page shown last may be one that went since; the app then starts with the memories.
        private func showMemoriesIfHidden() {
            if !pages.contains(page) { page = .memories }
        }

        /// For the chats to count as read and the list to show distances while one of them is on screen.
        private func updateAPRSVisibility() {
            model.isAPRSVisible = page.aprsPage != nil && scenePhase == .active
        }

        /// The number of new messages in the chats (ADR-0058).
        /// In a column at the side, the symbol stands near the edge of the screen, so the count stays closer to it.
        private func newMessages(_ axis: Axis) -> some View {
            CountBadge(count: model.newAPRSMessages, color: .red)
                .fixedSize()
                .offset(x: axis == .horizontal ? 10 : 2, y: -6)
        }

        /// A row below the pages, or a column at the side where the system puts vertical bars.
        private func pageBar(_ axis: Axis) -> some View {
            let layout = axis == .horizontal ? AnyLayout(HStackLayout()) : AnyLayout(VStackLayout(spacing: 12))
            return layout {
                ForEach(pages) { item in
                    Button {
                        withAnimation { page = item }
                    } label: {
                        Image(systemName: item.symbol)
                            .font(.title)
                            .imageScale(.large)
                            .overlay(alignment: .topTrailing) {
                                if item == .chats, model.newAPRSMessages > 0 {
                                    newMessages(axis)
                                }
                            }
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .contentShape(.rect)
                    }
                    // The symbols are large already and keep their size; a long press shows a page large instead.
                    .dynamicTypeSize(...DynamicTypeSize.large)
                    .accessibilityLabel(item.title)
                    .accessibilityShowsLargeContentViewer { Label(item.title, systemImage: item.symbol) }
                    .accessibilityValue(
                        item == .chats && model.newAPRSMessages > 0 ? "\(model.newAPRSMessages) new" : ""
                    )
                    .foregroundStyle(page == item ? Color.accentColor : Color.strongSecondary)
                    .accessibilityAddTraits(page == item ? .isSelected : [])
                    // For the UI tests, as the pages are all there at once and share names with links (ADR-0062).
                    .accessibilityIdentifier("page-\(item.title)")
                }
            }
        }
    }
#endif

extension EnvironmentValues {
    /// Whether the page that holds a view is the one shown, where pages sit side by side; elsewhere always.
    @Entry var isPageOnScreen = true
    /// The side where the system puts vertical bars, as a foldable iPhone does below its status bar; `nil` where it
    /// puts none, also before iOS 27.1. Set by `readsVerticalBarEdge()`.
    @Entry var verticalBarEdge: HorizontalEdge?
}

extension View {
    /// Passes on where the system puts vertical bars, which only iOS 27.1 and later tell.
    func readsVerticalBarEdge() -> some View {
        modifier(VerticalBarEdgeReader())
    }
}

private struct VerticalBarEdgeReader: ViewModifier {
    func body(content: Content) -> some View {
        #if os(iOS)
            if #available(iOS 27.1, *) {
                content.modifier(Reader())
            } else {
                content
            }
        #else
            content
        #endif
    }

    #if os(iOS)
        @available(iOS 27.1, *)
        private struct Reader: ViewModifier {
            @Environment(\.toolbarVerticalEdge) private var edge

            func body(content: Content) -> some View {
                content.environment(\.verticalBarEdge, edge)
            }
        }
    #endif
}
