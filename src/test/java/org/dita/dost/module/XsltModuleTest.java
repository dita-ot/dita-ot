/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2019 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.module;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import javax.xml.transform.stream.StreamSource;
import org.apache.tools.ant.util.MergingMapper;
import org.dita.dost.TestUtils;
import org.dita.dost.store.StreamStore;
import org.dita.dost.util.Job;
import org.dita.dost.util.XMLUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class XsltModuleTest {

  private final File resourceDir = TestUtils.getResourceDir(XsltModuleTest.class);

  @TempDir
  private File dir;

  @ParameterizedTest
  @CsvSource(
    {
      "out, topic.dita, ''",
      "out, topics/topic.dita, ../",
      "out, topics/deep/topic.dita, ../../",
      "out/maps, topic.dita, ../",
      "out/maps, ../topics/topic.dita, ../",
      "other, topics/topic.dita, ../",
    }
  )
  public void pathToOutputRoot(String destDir, String output, String exp) throws Exception {
    assertEquals(exp, transform(new File(dir, "out"), destDir, output));
  }

  @Test
  public void pathToOutputRoot_withoutJobOutputDir() throws Exception {
    assertEquals("../", transform(null, "out", "topics/topic.dita"));
  }

  private String transform(File outputDir, String destDir, String output) throws Exception {
    final File tempDir = new File(dir, "temp");
    Files.createDirectories(tempDir.toPath());
    Files.copy(new File(resourceDir, "src/topic.dita").toPath(), new File(tempDir, "topic.dita").toPath());

    final XMLUtils xmlUtils = new XMLUtils();
    final Job job = new Job(tempDir, new StreamStore(tempDir, xmlUtils));
    if (outputDir != null) {
      job.setOutputDir(outputDir);
    }

    final XsltModule module = new XsltModule();
    module.setLogger(new TestUtils.TestLogger());
    module.setJob(job);
    module.setXmlUtils(xmlUtils);
    module.setStyle(new StreamSource(new File(resourceDir, "src/path-to-output-root.xsl")));
    module.setSorceDir(tempDir);
    module.setIncludes(List.of(new File("topic.dita")));
    module.setDestinationDir(new File(dir, destDir));
    module.setMapper(new MergingMapper(output));
    module.execute(Map.of());

    final File result = dir.toPath().resolve(destDir).resolve(output).normalize().toFile();
    return xmlUtils.getDocumentBuilder().parse(result).getDocumentElement().getAttribute("path");
  }
}
