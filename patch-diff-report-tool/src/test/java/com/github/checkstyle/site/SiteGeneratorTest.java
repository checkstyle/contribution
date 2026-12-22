///////////////////////////////////////////////////////////////////////////////////////////////
// checkstyle: Checks Java source code and other text files for adherence to a set of rules.
// Copyright (C) 2001-2026 the original author or authors.
//
// This library is free software; you can redistribute it and/or
// modify it under the terms of the GNU Lesser General Public
// License as published by the Free Software Foundation; either
// version 2.1 of the License, or (at your option) any later version.
//
// This library is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
// Lesser General Public License for more details.
//
// You should have received a copy of the GNU Lesser General Public
// License along with this library; if not, write to the Free Software
// Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
///////////////////////////////////////////////////////////////////////////////////////////////

package com.github.checkstyle.site;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Assert;
import org.junit.Test;

import com.github.checkstyle.Main;
import com.github.checkstyle.internal.AbstractTest;

public class SiteGeneratorTest extends AbstractTest {

    @Test
    public void testConstructor() throws Exception {
        assertUtilsClassHasPrivateConstructor(SiteGenerator.class);
    }

    @Test
    public void testRefFilesShortensHeadingsCrossPlatform() throws Exception {
        final File repoDir = folder.newFolder("repo");
        final Path repoPath = repoDir.toPath();
        final Path mainFile = repoPath.resolve("src").resolve("main").resolve("java")
                .resolve("com").resolve("example").resolve("Sample.java");
        final Path testFile = repoPath.resolve("src").resolve("test").resolve("resources")
                .resolve("com").resolve("example").resolve("TestSample.java");
        Files.createDirectories(mainFile.getParent());
        Files.createDirectories(testFile.getParent());
        Files.writeString(mainFile,
                """
                package com.example;
                public class Sample {}
                """,
                StandardCharsets.UTF_8);
        Files.writeString(testFile,
                """
                package com.example;
                public class TestSample {}
                """,
                StandardCharsets.UTF_8);

        final File configFile = folder.newFile("patch-config.xml");
        Files.writeString(configFile.toPath(),
                """
                <?xml version="1.0"?>
                <!DOCTYPE module PUBLIC "-//Checkstyle//DTD Checkstyle Configuration 1.3//EN"
                    "https://checkstyle.org/dtds/configuration_1_3.dtd">
                <module name="Checker">
                  <module name="TreeWalker">
                    <module name="FallThrough"/>
                  </module>
                </module>
                """,
                StandardCharsets.UTF_8);

        final File reportFile = folder.newFile("patch-report.xml");
        Files.writeString(reportFile.toPath(),
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <checkstyle version="10.0">
                <file name="%s">
                <error line="2" severity="warning" message="msg1" source="FallThrough"/>
                </file>
                <file name="%s">
                <error line="2" severity="warning" message="msg2" source="FallThrough"/>
                </file>
                </checkstyle>
                """.formatted(mainFile, testFile),
                StandardCharsets.UTF_8);

        final File outputDir = folder.newFolder("out");
        Main.main("--patchReport", reportFile.getAbsolutePath(),
                "--output", outputDir.getAbsolutePath(),
                "--patchConfig", configFile.getAbsolutePath(),
                "--refFiles", repoDir.getAbsolutePath(),
                "--shortFilePaths");

        final String html = Files.readString(outputDir.toPath().resolve("index.html"),
                StandardCharsets.UTF_8);
        final String expectedMainHeading = "<h3>com" + File.separator + "example"
                + File.separator + "Sample.java</h3>";
        final String expectedTestHeading = "<h3>src" + File.separator + "test" + File.separator
                + "resources" + File.separator + "com" + File.separator + "example"
                + File.separator + "TestSample.java</h3>";

        Assert.assertFalse("Absolute refFiles path should be stripped from report headings",
                html.contains(repoDir.getAbsolutePath()));
        Assert.assertTrue("Expected shortened src/main/java heading: " + expectedMainHeading,
                html.contains(expectedMainHeading));
        Assert.assertTrue("Expected relativized src/test/resources heading: "
                + expectedTestHeading, html.contains(expectedTestHeading));
        final File xrefDir = new File(outputDir, "xref");
        final String[] xrefFiles = xrefDir.list();
        Assert.assertNotNull("Expected xref directory to exist", xrefFiles);
        Assert.assertEquals("Expected 2 shortened xref files", 2, xrefFiles.length);
        for (final String xrefFile : xrefFiles) {
            Assert.assertTrue("Expected numbered FileN.html xref, got: " + xrefFile,
                    xrefFile.matches("File\\d+\\.html"));
        }
    }

}
