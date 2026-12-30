// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * HermiT is LGPL-3.0 and the OWL API is large: only this artifact may depend on them, and no
 * other artifact may depend on this one, unless the dependency is optional, so a project never
 * carries a reasoner unless it adds the check itself, in test scope.
 */
@DisplayName("Only meta-semantic-check depends on the reasoner")
class ReasonerStaysInTheCheckTest {

    private static final Pattern MODULE = Pattern.compile("<module>([^<]+)</module>");
    private static final Pattern REASONER = Pattern.compile(
            "<groupId>net\\.sourceforge\\.owlapi</groupId>|<artifactId>[^<]*(?:owlapi|hermit)[^<]*</artifactId>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHECK_DEPENDENCY = Pattern.compile(
            "<artifactId>meta-semantic-check</artifactId>(.*?)</dependency>", Pattern.DOTALL);

    @Test
    @DisplayName("no other module names the OWL API or HermiT, or needs this artifact; a sample uses it in test scope only")
    void noOtherArtifactCarriesTheReasoner() throws IOException {
        Path root = Path.of("").toAbsolutePath().getParent();
        String parent = Files.readString(root.resolve("pom.xml"), StandardCharsets.UTF_8);
        List<Path> poms = new ArrayList<>();
        List<Path> samplePoms = new ArrayList<>();
        Matcher m = MODULE.matcher(parent);
        while (m.find()) {
            if (!m.group(1).equals("meta-semantic-check")) {
                poms.add(root.resolve(m.group(1)).resolve("pom.xml"));
            }
        }
        try (Stream<Path> samples = Files.list(root.resolve("samples"))) {
            samples.map(s -> s.resolve("pom.xml")).filter(Files::exists).forEach(samplePoms::add);
        }
        assertThat(poms).as("modules found in the parent pom").hasSizeGreaterThanOrEqualTo(4);
        assertThat(samplePoms).as("sample projects found").isNotEmpty();

        assertThat(REASONER.matcher(parent).find()).as("the parent pom names the reasoner").isFalse();
        for (Path pom : poms) {
            String text = Files.readString(pom, StandardCharsets.UTF_8);
            assertThat(REASONER.matcher(text).find()).as("%s names the OWL API or HermiT", pom).isFalse();
            Matcher dep = CHECK_DEPENDENCY.matcher(text);
            while (dep.find()) {
                assertThat(dep.group(1)).as("%s depends on meta-semantic-check and passes it on", pom)
                        .contains("<optional>true</optional>");
            }
        }
        // A sample is a user's project: it may use the check, in test scope, as the README says.
        for (Path pom : samplePoms) {
            String text = Files.readString(pom, StandardCharsets.UTF_8);
            assertThat(REASONER.matcher(text).find()).as("%s names the OWL API or HermiT", pom).isFalse();
            Matcher dep = CHECK_DEPENDENCY.matcher(text);
            while (dep.find()) {
                assertThat(dep.group(1)).as("%s uses meta-semantic-check outside test scope", pom)
                        .contains("<scope>test</scope>");
            }
        }
    }
}
