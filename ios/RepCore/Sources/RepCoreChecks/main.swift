import Foundation

rulesChecks()
try seedChecks()
try repoChecks()
eatChecks()
healthChecks()
miscChecks()

print("\n\(checks) checks, \(failures.count) failed")
for f in failures { print("FAILED \(f)") }
exit(failures.isEmpty ? 0 : 1)
