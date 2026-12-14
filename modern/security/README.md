# CardDemo Security CI & Hardening (`modern/security/`)

Security verification artifacts for `.github/workflows/modern-security.yml`:

| File | Purpose |
|---|---|
| `dependency-check-suppressions.xml` | Pinned OWASP Dependency-Check suppressions (`groupId/[^/@]+@<version>` for BOM baseline CVEs with expiry, plus documented false positives). |
| `codeql-config.yml` | CodeQL `java-kotlin` configuration scoped to `modern/` (excluding `**/target/**`). |
| `codeql-suppressions.json` | Documented `(rule, path)` exclusions applied to CodeQL SARIF output before `upload-sarif`. |
| `filter-sarif.py` | Strips documented suppressions from CodeQL SARIF files and fails CI if any error/warning alerts remain. |
| `pom.xml` + `src/test/java/com/carddemo/security/` | Standalone JUnit 5 hardening checks covering auth/session isolation, role enforcement, open-redirect safety, SQL parameterization, XSS (`th:utext`) avoidance, and suppression hygiene. |

## Running Locally

```bash
# 1. Install reactor modules (skip tests)
mvn -f modern/pom.xml -B -q install -DskipTests

# 2. Run security hardening tests (auth/session + SQL parameterization + policy checks)
mvn -f modern/security/pom.xml -B test

# 3. Run OWASP Dependency-Check with the NVD cache feed (no NVD_API_KEY required)
mvn -f modern/pom.xml -B -N org.owasp:dependency-check-maven:12.1.0:update-only \
  -DdataDirectory="$HOME/.dependency-check-data" \
  -DnvdDatafeedUrl=https://dependency-check.github.io/DependencyCheck_Builder/nvd_cache/

mvn -f modern/pom.xml -B org.owasp:dependency-check-maven:12.1.0:aggregate \
  -DfailBuildOnCVSS=7 \
  -DautoUpdate=false \
  -DdataDirectory="$HOME/.dependency-check-data" \
  -DsuppressionFiles="$(pwd)/modern/security/dependency-check-suppressions.xml" \
  -DossindexAnalyzerEnabled=false -DretireJsAnalyzerEnabled=false \
  -DnodeAnalyzerEnabled=false -DnodeAuditAnalyzerEnabled=false \
  -DassemblyAnalyzerEnabled=false
```
