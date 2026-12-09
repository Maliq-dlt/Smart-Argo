// swift-tools-version: 6.1
import PackageDescription

let package = Package(
    name: "TaneCore",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [.library(name: "TaneCore", targets: ["TaneCore"])],
    dependencies: [
        .package(url: "https://github.com/supabase/supabase-swift.git", exact: "2.55.8")
    ],
    targets: [
        .target(name: "TaneCore", dependencies: [.product(name: "Supabase", package: "supabase-swift")]),
        .testTarget(name: "TaneCoreTests", dependencies: ["TaneCore"])
    ]
)
