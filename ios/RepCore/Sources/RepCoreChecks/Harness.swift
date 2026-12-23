import Foundation

// A tiny test runner. XCTest and Swift Testing don't come usable with the Command Line Tools alone.
var checks = 0
var failures: [String] = []
private var current = ""

func test(_ name: String, _ body: () throws -> Void) {
    current = name
    let before = failures.count
    do { try body() } catch { failures.append("\(name): threw \(error)") }
    print(failures.count == before ? "  ok    \(name)" : "  FAIL  \(name)")
}

func equal<T: Equatable>(_ a: T, _ b: T, _ note: String = "", line: Int = #line) {
    checks += 1
    if a != b { failures.append("\(current) (line \(line)) \(note): got \(a), expected \(b)") }
}

func check(_ ok: Bool, _ note: String = "", line: Int = #line) {
    checks += 1
    if !ok { failures.append("\(current) (line \(line)) \(note)") }
}

func message(_ body: () throws -> Void) -> String? {
    do { try body(); return nil } catch { return error.localizedDescription }
}

let repoRoot = URL(fileURLWithPath: #filePath)
    .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

func repoFile(_ path: String) throws -> Data { try Data(contentsOf: repoRoot.appendingPathComponent(path)) }
