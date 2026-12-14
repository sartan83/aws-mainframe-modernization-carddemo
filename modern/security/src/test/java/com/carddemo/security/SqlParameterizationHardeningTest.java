package com.carddemo.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static hardening checks across {@code modern/} verifying:
 * <ul>
 *   <li>SQL parameterization (no raw JDBC Statement concatenation, no dynamic JPQL/native SQL concatenation)</li>
 *   <li>Thymeleaf XSS hardening (no unescaped {@code th:utext})</li>
 *   <li>No OS command execution in production {@code src/main/java} sources</li>
 *   <li>Policy hygiene for OWASP Dependency-Check and CodeQL suppression files</li>
 * </ul>
 */
class SqlParameterizationHardeningTest {

    private static final Pattern RAW_JDBC_STATEMENT = Pattern.compile(
            "\\b(createStatement|DriverManager\\.getConnection|Statement\\.execute(?:Query|Update)?)\\b");

    private static final Pattern CONCATENATED_QUERY_CALL = Pattern.compile(
            "(createNativeQuery|createQuery|jdbcTemplate\\.[a-zA-Z]+)\\s*\\([^;)]*\"[^\"]*\"\\s*\\+");

    private static final Pattern CONCATENATED_AT_QUERY = Pattern.compile(
            "@Query\\s*\\([^)]*\\+");

    private static final Pattern PROD_PROCESS_EXEC = Pattern.compile(
            "\\b(Runtime\\.getRuntime\\(\\)\\.exec|new\\s+ProcessBuilder)\\b");

    private static final Pattern THYMELEAF_UNESCAPED = Pattern.compile(
            "\\bth:utext\\b");

    private static Path modernRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (cwd.getFileName() != null && cwd.getFileName().toString().equals("security")) {
            return cwd.getParent();
        }
        if (Files.isDirectory(cwd.resolve("modern"))) {
            return cwd.resolve("modern");
        }
        return cwd;
    }

    private static List<Path> findMainJavaFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> p.toString().contains("/src/main/java/"))
                    .sorted()
                    .toList();
        }
    }

    @Test
    void productionJavaSourcesContainNoRawJdbcStatementsOrSqlConcatenation() throws IOException {
        Path root = modernRoot();
        List<Path> javaFiles = findMainJavaFiles(root);
        assertThat(javaFiles).isNotEmpty();

        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            String rel = root.relativize(file).toString();
            if (RAW_JDBC_STATEMENT.matcher(content).find()) {
                violations.add("Raw JDBC Statement/DriverManager in " + rel);
            }
            if (CONCATENATED_QUERY_CALL.matcher(content).find()) {
                violations.add("Concatenated SQL/JPQL query call in " + rel);
            }
            if (CONCATENATED_AT_QUERY.matcher(content).find()) {
                violations.add("Concatenated @Query annotation in " + rel);
            }
        }

        assertThat(violations)
                .as("SQL parameterization violations in modern/*/src/main/java")
                .isEmpty();
    }

    @Test
    void allDataRepositoriesUseSpringDataJpaWithParameterizedQueries() throws IOException {
        Path repoDir = modernRoot().resolve("carddemo-data/src/main/java/com/carddemo/data/repository");
        assertThat(Files.isDirectory(repoDir)).isTrue();

        List<Path> repos;
        try (Stream<Path> walk = Files.walk(repoDir)) {
            repos = walk.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
        assertThat(repos).hasSizeGreaterThanOrEqualTo(10);

        for (Path repo : repos) {
            String content = Files.readString(repo, StandardCharsets.UTF_8);
            assertThat(content)
                    .as("Repository %s must extend JpaRepository or CrudRepository", repo.getFileName())
                    .containsPattern("extends\\s+(JpaRepository|CrudRepository|PagingAndSortingRepository)<");
            assertThat(CONCATENATED_AT_QUERY.matcher(content).find())
                    .as("Repository %s must not use concatenated @Query", repo.getFileName())
                    .isFalse();
        }
    }

    @Test
    void productionJavaSourcesContainNoOsCommandExecution() throws IOException {
        Path root = modernRoot();
        List<Path> javaFiles = findMainJavaFiles(root);
        assertThat(javaFiles).isNotEmpty();

        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (PROD_PROCESS_EXEC.matcher(content).find()) {
                violations.add("OS process execution in " + root.relativize(file));
            }
        }

        assertThat(violations)
                .as("Production code must not invoke Runtime.exec or ProcessBuilder")
                .isEmpty();
    }

    @Test
    void thymeleafTemplatesAvoidUnescapedUtextRendering() throws IOException {
        Path root = modernRoot();
        List<Path> templates;
        try (Stream<Path> walk = Files.walk(root)) {
            templates = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".html"))
                    .filter(p -> p.toString().contains("/src/main/resources/templates/"))
                    .sorted()
                    .toList();
        }
        assertThat(templates).isNotEmpty();

        List<String> violations = new ArrayList<>();
        for (Path template : templates) {
            String content = Files.readString(template, StandardCharsets.UTF_8);
            if (THYMELEAF_UNESCAPED.matcher(content).find()) {
                violations.add("Unescaped th:utext in " + root.relativize(template));
            }
        }

        assertThat(violations)
                .as("Thymeleaf templates must use escaped th:text instead of th:utext")
                .isEmpty();
    }

    @Test
    void dependencyCheckSuppressionsAreWellFormedAndVersionPinned() throws Exception {
        Path suppressionsXml = modernRoot().resolve("security/dependency-check-suppressions.xml");
        assertThat(Files.isRegularFile(suppressionsXml)).isTrue();

        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setNamespaceAware(true);
        Document doc = dbf.newDocumentBuilder().parse(suppressionsXml.toFile());

        NodeList suppressNodes = doc.getElementsByTagNameNS("*", "suppress");
        assertThat(suppressNodes.getLength()).isGreaterThan(0);

        for (int i = 0; i < suppressNodes.getLength(); i++) {
            Element suppress = (Element) suppressNodes.item(i);
            NodeList notes = suppress.getElementsByTagNameNS("*", "notes");
            assertThat(notes.getLength())
                    .as("Suppress entry #%d must have <notes>", i)
                    .isEqualTo(1);
            assertThat(notes.item(0).getTextContent().trim()).isNotEmpty();

            NodeList purls = suppress.getElementsByTagNameNS("*", "packageUrl");
            assertThat(purls.getLength())
                    .as("Suppress entry #%d must pin a <packageUrl>", i)
                    .isEqualTo(1);
            String purl = purls.item(0).getTextContent().trim();
            if (!suppress.getAttribute("until").isEmpty()) {
                assertThat(purl)
                        .as("Baseline suppression #%d with until= must pin exact version (@)", i)
                        .contains("@");
            }
        }
    }

    @Test
    void codeqlSuppressionsReferenceExistingFilesWithReasons() throws IOException {
        Path repoRoot = modernRoot().getParent();
        Path suppressionsJson = modernRoot().resolve("security/codeql-suppressions.json");
        assertThat(Files.isRegularFile(suppressionsJson)).isTrue();

        ObjectMapper mapper = new ObjectMapper();
        List<Map<String, String>> entries = mapper.readValue(
                suppressionsJson.toFile(), new TypeReference<>() {});

        for (Map<String, String> entry : entries) {
            assertThat(entry.get("rule")).isNotBlank();
            assertThat(entry.get("path")).isNotBlank();
            assertThat(entry.get("reason")).isNotBlank();
            assertThat(Files.isRegularFile(repoRoot.resolve(entry.get("path"))))
                    .as("Suppressed CodeQL path must exist: %s", entry.get("path"))
                    .isTrue();
        }
    }
}
