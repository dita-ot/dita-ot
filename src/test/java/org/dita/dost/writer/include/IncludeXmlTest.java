/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2026 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.writer.include;

import static org.dita.dost.util.Constants.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.File;
import java.io.IOException;
import org.dita.dost.TestUtils.CachingLogger;
import org.dita.dost.TestUtils.CachingLogger.Message;
import org.dita.dost.store.StreamStore;
import org.dita.dost.util.Job;
import org.dita.dost.util.XMLUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xml.sax.helpers.DefaultHandler;

public class IncludeXmlTest {

  @TempDir
  private File tempDir;

  @Test
  public void include_external() throws IOException {
    final CachingLogger logger = new CachingLogger();
    final IncludeXml includeXml = new IncludeXml(
      new Job(tempDir, new StreamStore(tempDir, new XMLUtils())),
      tempDir.toURI().resolve("topic.dita"),
      new DefaultHandler(),
      logger
    );

    final boolean included = includeXml.include(
      new XMLUtils.AttributesBuilder()
        .add(ATTRIBUTE_NAME_CLASS, MATHML_D_MATHMLREF_2.toString())
        .add(ATTRIBUTE_NAME_HREF, "https://example.com/test.mml")
        .add(ATTRIBUTE_NAME_SCOPE, ATTR_SCOPE_VALUE_EXTERNAL)
        .add(ATTRIBUTE_NAME_PARSE, "xml")
        .build()
    );

    assertFalse(included);
    assertEquals(1, logger.getMessages().size());
    assertEquals(Message.Level.ERROR, logger.getMessages().get(0).level());
  }
}
