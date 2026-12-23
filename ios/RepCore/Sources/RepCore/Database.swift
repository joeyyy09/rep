import Foundation
import SQLite3

public struct DatabaseError: LocalizedError {
    public var message: String
    public var errorDescription: String? { message }
}

/// A small table of JSON rows in SQLite: (kind, id) → JSON. Rep's data is small enough to live in memory, so
/// SQLite is here for safe, atomic writes of only the rows that changed.
final class Database {
    struct Change { var kind: String, id: String, json: Data? }

    static let schemaVersion: Int32 = 1
    private var db: OpaquePointer?
    private let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

    init(path: String) throws {
        guard sqlite3_open_v2(path, &db, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE, nil) == SQLITE_OK else {
            let e = failure("open")
            sqlite3_close(db)
            throw e
        }
        sqlite3_busy_timeout(db, 2000)
        try exec("PRAGMA journal_mode = WAL")
        let version = try userVersion()
        guard version <= Self.schemaVersion else {
            throw DatabaseError(message: "This data was saved by a newer version of Rep. Update the app to open it.")
        }
        try exec("CREATE TABLE IF NOT EXISTS row (kind TEXT NOT NULL, id TEXT NOT NULL, json BLOB NOT NULL, PRIMARY KEY (kind, id)) WITHOUT ROWID")
        try exec("PRAGMA user_version = \(Self.schemaVersion)")
    }

    deinit { sqlite3_close(db) }

    private func failure(_ what: String) -> DatabaseError {
        DatabaseError(message: "Storage error (\(what)): \(db.map { String(cString: sqlite3_errmsg($0)) } ?? "no database")")
    }

    private func exec(_ sql: String) throws {
        guard sqlite3_exec(db, sql, nil, nil, nil) == SQLITE_OK else { throw failure(sql.components(separatedBy: " ")[0]) }
    }

    private func query(_ sql: String, bind: (OpaquePointer) -> Void = { _ in }, row: (OpaquePointer) throws -> Void) throws {
        var s: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &s, nil) == SQLITE_OK, let s else { throw failure("prepare") }
        defer { sqlite3_finalize(s) }
        bind(s)
        while true {
            switch sqlite3_step(s) {
            case SQLITE_ROW: try row(s)
            case SQLITE_DONE: return
            default: throw failure("step")
            }
        }
    }

    private func userVersion() throws -> Int32 {
        var v: Int32 = 0
        try query("PRAGMA user_version") { v = sqlite3_column_int($0, 0) }
        return v
    }

    func load(_ each: (_ kind: String, _ id: String, _ json: Data) throws -> Void) throws {
        try query("SELECT kind, id, json FROM row") { s in
            let n = Int(sqlite3_column_bytes(s, 2))
            let json = sqlite3_column_blob(s, 2).map { Data(bytes: $0, count: n) } ?? Data()
            try each(String(cString: sqlite3_column_text(s, 0)), String(cString: sqlite3_column_text(s, 1)), json)
        }
    }

    /// All of the changes are saved, or none of them.
    func apply(_ changes: [Change]) throws {
        if changes.isEmpty { return }
        try exec("BEGIN IMMEDIATE")
        do {
            for c in changes {
                if let json = c.json {
                    try query("INSERT INTO row (kind, id, json) VALUES (?, ?, ?) ON CONFLICT (kind, id) DO UPDATE SET json = excluded.json", bind: { s in
                        sqlite3_bind_text(s, 1, c.kind, -1, transient)
                        sqlite3_bind_text(s, 2, c.id, -1, transient)
                        _ = json.withUnsafeBytes { sqlite3_bind_blob(s, 3, $0.baseAddress, Int32($0.count), transient) }
                    }, row: { _ in })
                } else {
                    try query("DELETE FROM row WHERE kind = ? AND id = ?", bind: { s in
                        sqlite3_bind_text(s, 1, c.kind, -1, transient)
                        sqlite3_bind_text(s, 2, c.id, -1, transient)
                    }, row: { _ in })
                }
            }
            try exec("COMMIT")
        } catch {
            try? exec("ROLLBACK")
            throw error
        }
    }
}
