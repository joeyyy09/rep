// swift-tools-version: 5.10
import PackageDescription

// Everything about Rep that isn't a screen: rules, seed data, storage, meal plans, health sums.
// No third-party packages. SQLite is the system library.
let package = Package(
    name: "RepCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "RepCore", targets: ["RepCore"])],
    targets: [
        .target(name: "RepCore", swiftSettings: [.enableUpcomingFeature("BareSlashRegexLiterals")]),
        // A plain executable instead of XCTest, so the checks also run with only the Command Line Tools installed.
        .executableTarget(name: "RepCoreChecks", dependencies: ["RepCore"],
                          swiftSettings: [.enableUpcomingFeature("BareSlashRegexLiterals")]),
    ]
)
