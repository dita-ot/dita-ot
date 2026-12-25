/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2019 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.project;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.SAXException;

public class XmlReaderTest {

  private XmlReader xmlReader;

  @BeforeEach
  public void setUp() {
    xmlReader = new XmlReader();
  }

  @Test
  public void deserializeXmlSimple() throws IOException, SAXException {
    try (InputStream in = getClass().getClassLoader().getResourceAsStream("org/dita/dost/project/simple.xml")) {
      final ProjectBuilder project = xmlReader.read(in, URI.create("classpath:org/dita/dost/project/simple.xml"));
      assertEquals(1, project.deliverables().size());
      final ProjectBuilder.Deliverable deliverable = project.deliverables().get(0);
      assertEquals("Name", deliverable.name());
      assertEquals("site", deliverable.id());
      assertNotNull(deliverable.context());
      assertEquals("Site", deliverable.context().name());
      assertEquals("site", deliverable.context().id());
      assertNull(deliverable.context().idref());
      assertNotNull(deliverable.context().input());
      assertEquals(1, deliverable.context().profiles().ditavals().size());
      assertEquals("./site", deliverable.output().toString());
      final ProjectBuilder.Publication publication = deliverable.publication();
      assertEquals("Site", publication.name());
      assertEquals("sitePub", publication.id());
      assertNull(publication.idref());
      assertEquals("html5", publication.transtype());
      assertEquals(5, publication.params().size());
      assertEquals("args.gen.task.lbl", publication.params().get(0).name());
      assertEquals("YES", publication.params().get(0).value());
      assertNull(publication.params().get(0).href());
      assertEquals("", publication.params().get(4).value());
      assertTrue(project.includes().isEmpty());
      assertTrue(project.publications().isEmpty());
      assertTrue(project.contexts().isEmpty());
    }
  }

  @Test
  public void deserializeXmlCommon() throws IOException, URISyntaxException, SAXException {
    final ProjectBuilder project = xmlReader.read(
      getClass().getClassLoader().getResource("org/dita/dost/project/common.xml").toURI()
    );
    assertTrue(project.deliverables().isEmpty());
    assertTrue(project.includes().isEmpty());
    assertEquals(1, project.contexts().size());
    assertEquals(1, project.publications().size());
  }

  @Test
  public void deserializeXmlProduct() throws IOException, SAXException {
    try (InputStream input = getClass().getClassLoader().getResourceAsStream("org/dita/dost/project/product.xml")) {
      final ProjectBuilder project = xmlReader.read(input, null);
      assertEquals(1, project.deliverables().size());
      assertEquals(0, project.publications().size());
      assertEquals("common-sitePub2", project.deliverables().get(0).publication().idref());
    }
  }

  @Test
  public void deserializeXmlMinimal() throws IOException, SAXException {
    try (InputStream input = getClass().getClassLoader().getResourceAsStream("org/dita/dost/project/minimal.xml")) {
      final ProjectBuilder project = xmlReader.read(input, null);
      assertEquals(1, project.deliverables().size());
    }
  }

  @Test
  public void deserializeXmlForeign() throws IOException, SAXException {
    try (InputStream input = getClass().getClassLoader().getResourceAsStream("org/dita/dost/project/foreign.xml")) {
      xmlReader.setLax(true);
      final ProjectBuilder project = xmlReader.read(input, null);
      assertEquals(1, project.deliverables().size());
    }
  }

  @Test
  public void deserializeXmlForeignStrict() throws IOException, SAXException {
    assertThrows(
      SAXException.class,
      () -> {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("org/dita/dost/project/foreign.xml")) {
          xmlReader.read(input, null);
        }
      }
    );
  }

  @ParameterizedTest
  @ValueSource(
    strings = {
      "invalid_input_href", "invalid_missing_output", "invalid_missing_transtype", "invalid_missing_param_value",
    }
  )
  public void deserializeXml_validationFails(String name) throws IOException, SAXException {
    assertThrows(
      SAXException.class,
      () -> {
        try (
          InputStream input = getClass().getClassLoader().getResourceAsStream("org/dita/dost/project/" + name + ".xml")
        ) {
          xmlReader.read(input, null);
        }
      }
    );
  }
}
