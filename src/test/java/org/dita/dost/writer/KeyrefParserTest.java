/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2011 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */
package org.dita.dost.writer;

import static org.dita.dost.TestUtils.assertXMLEqual;
import static org.dita.dost.util.Constants.*;
import static org.dita.dost.util.KeyScope.ROOT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import net.sf.saxon.s9api.*;
import net.sf.saxon.s9api.streams.Steps;
import net.sf.saxon.sapling.SaplingElement;
import net.sf.saxon.sapling.SaplingNode;
import net.sf.saxon.sapling.SaplingText;
import net.sf.saxon.sapling.Saplings;
import org.dita.dost.TestUtils;
import org.dita.dost.reader.KeyrefReader;
import org.dita.dost.store.CacheStore;
import org.dita.dost.store.StreamStore;
import org.dita.dost.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xmlunit.builder.DiffBuilder;
import org.xmlunit.diff.Diff;

public class KeyrefParserTest {

  private static final File resourceDir = TestUtils.getResourceDir(KeyrefParserTest.class);
  private static final File srcDir = new File(resourceDir, "src");
  private static final File expDir = new File(resourceDir, "exp");

  private static final XMLUtils xmlUtils = new XMLUtils();

  @TempDir
  private File tempDir;

  @ParameterizedTest
  @MethodSource("testWriteArguments")
  public void testWrite(Path file, Path map) throws Exception {
    TestUtils.copy(srcDir, tempDir);

    final KeyScope keyDefinition = readKeyMap(map);
    final KeyrefParser parser = new KeyrefParser();
    parser.setLogger(new TestUtils.TestLogger());
    parser.setJob(new Job(tempDir, new StreamStore(tempDir, new XMLUtils())));
    parser.setKeyDefinition(keyDefinition);
    parser.setCurrentFile(Paths.get(tempDir.getAbsolutePath(), file.toString()).toUri());
    parser.write(Paths.get(tempDir.getAbsolutePath(), file.toString()).toFile());

    try {
      assertXMLEqual(
        new InputSource(Paths.get(expDir.getAbsolutePath(), file.toString()).toUri().toString()),
        new InputSource(Paths.get(tempDir.getAbsolutePath(), file.toString()).toUri().toString())
      );
    } catch (AssertionError e) {
      System.err.write(Files.readAllBytes(Paths.get(tempDir.getAbsolutePath(), file.toString())));
      throw e;
    }
  }

  private static Stream<Arguments> testWriteArguments() {
    return Stream.of(
      Arguments.of(Paths.get("whitespace.xml"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("a.xml"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("subdir", "subdirtopic.xml"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("id.xml"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("fallback.xml"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("b.ditamap"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("d.ditamap"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("copy-to-keys.ditamap"), Paths.get("keys.ditamap")),
      Arguments.of(Paths.get("subdir", "c.ditamap"), Paths.get("subdir", "c.ditamap")),
      Arguments.of(Paths.get("keytext.dita"), Paths.get("keytext.ditamap")),
      Arguments.of(Paths.get("priority.dita"), Paths.get("priority.ditamap"))
    );
  }

  @Test
  public void compatibulityMode() throws Exception {
    Path file = Paths.get("compatibility.xml");
    Path map = Paths.get("keys.ditamap");

    TestUtils.copy(srcDir, tempDir);

    final KeyScope keyDefinition = readKeyMap(map);
    final KeyrefParser parser = new KeyrefParser();
    parser.setLogger(new TestUtils.TestLogger());
    parser.setJob(new Job(tempDir, new StreamStore(tempDir, new XMLUtils())));
    parser.setKeyDefinition(keyDefinition);
    parser.setCurrentFile(Paths.get(tempDir.getAbsolutePath(), file.toString()).toUri());
    parser.setCompatibilityMode(false);
    parser.write(Paths.get(tempDir.getAbsolutePath(), file.toString()).toFile());

    assertXMLEqual(
      new InputSource(Paths.get(expDir.getAbsolutePath(), file.toString()).toUri().toString()),
      new InputSource(Paths.get(tempDir.getAbsolutePath(), file.toString()).toUri().toString())
    );
  }

  @Test
  public void replaceKeyref() throws Exception {
    Path file = Paths.get("replace-keyref.xml");
    Path map = Paths.get("keys.ditamap");

    TestUtils.copy(srcDir, tempDir);

    final KeyScope keyDefinition = readKeyMap(map);
    final KeyrefParser parser = new KeyrefParser();
    parser.setLogger(new TestUtils.TestLogger());
    parser.setJob(new Job(tempDir, new StreamStore(tempDir, new XMLUtils())));
    parser.setKeyDefinition(keyDefinition);
    parser.setCurrentFile(Paths.get(tempDir.getAbsolutePath(), file.toString()).toUri());
    parser.setReplaceKeyref(true);
    parser.write(Paths.get(tempDir.getAbsolutePath(), file.toString()).toFile());

    assertXMLEqual(
      new InputSource(Paths.get(expDir.getAbsolutePath(), file.toString()).toUri().toString()),
      new InputSource(Paths.get(tempDir.getAbsolutePath(), file.toString()).toUri().toString())
    );
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("testDomToSaxArguments")
  public void testDomToSax(String ignore, SaplingElement src, SaplingNode exp, boolean retainElements)
    throws SaxonApiException, SAXException {
    final BuildingContentHandler buildingContentHandler = xmlUtils
      .getProcessor()
      .newDocumentBuilder()
      .newBuildingContentHandler();
    final KeyrefParser parser = new KeyrefParser();
    parser.setContentHandler(buildingContentHandler);
    final XdmNode xdmNode = src.toXdmNode(xmlUtils.getProcessor());

    buildingContentHandler.startDocument();
    parser.domToSax(xdmNode, retainElements);
    buildingContentHandler.endDocument();

    final XdmNode expNode = Saplings.elem("wrapper").withChild(exp).toXdmNode(xmlUtils.getProcessor());
    final Diff d = DiffBuilder
      .compare(expNode.toString())
      .withTest("<wrapper>" + buildingContentHandler.getDocumentNode().toString() + "</wrapper>")
      .ignoreWhitespace()
      .build();
    if (d.hasDifferences()) {
      System.err.println(expNode);
      System.err.println("<wrapper>" + buildingContentHandler.getDocumentNode().toString() + "</wrapper>");
      throw new AssertionError(d.toString());
    }
  }

  private static Stream<Arguments> testDomToSaxArguments() {
    final SaplingText characters = Saplings.text("text");
    final QName xmlLang = new QName("xml", XMLConstants.XML_NS_URI, "lang");
    final SaplingElement keyword = Saplings
      .elem(TOPIC_KEYWORD.localName)
      .withAttr("class", TOPIC_KEYWORD.toString())
      .withAttr(xmlLang, "en")
      .withChild(characters);
    final SaplingElement tm = Saplings
      .elem(TOPIC_TM.localName)
      .withAttr("class", TOPIC_TM.toString())
      .withAttr(xmlLang, "en")
      .withChild(characters);
    final SaplingElement text = Saplings
      .elem(TOPIC_TEXT.localName)
      .withAttr("class", TOPIC_TEXT.toString())
      .withAttr(xmlLang, "en")
      .withChild(characters);
    final SaplingElement keywordWithTm = Saplings
      .elem(TOPIC_KEYWORD.localName)
      .withAttr("class", TOPIC_KEYWORD.toString())
      .withAttr(xmlLang, "en")
      .withChild(tm);
    final SaplingElement keywordWithText = Saplings
      .elem(TOPIC_KEYWORD.localName)
      .withAttr("class", TOPIC_KEYWORD.toString())
      .withAttr(xmlLang, "en")
      .withChild(text);
    return Stream.of(
      Arguments.of("keyword > #text, strip", keyword, characters, false),
      Arguments.of("keyword > tm > #text, strip", keywordWithTm, tm, false),
      Arguments.of("keyword > text > #text, strip", keywordWithText, text, false),
      Arguments.of("keyword > #text, retain", keyword, keyword, true),
      Arguments.of("keyword > tm > #text, retain", keywordWithTm, keywordWithTm, true),
      Arguments.of("keyword > text > #text, retain", keywordWithText, keywordWithText, true)
    );
  }

  @Nested
  class ProcessElementTest {

    private KeyrefParser parser;

    @BeforeEach
    void setUp() {
      parser = new KeyrefParser();
      parser.setLogger(new TestUtils.TestLogger());
      parser.setCurrentFile(URI.create("file:/baz.dita"));
      parser.setTopicIdCache(new HashMap<>(Map.of(URI.create("file:/foo.dita"), "topic-id")));
    }

    static Stream<Arguments> noKeyArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo");
      var srcWithHref = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo",
        ATTRIBUTE_NAME_HREF,
        "fallback.dita"
      );
      return Stream.of(
        Arguments.of("undefined key", createKeyScope("bar", "foo.dita", null, null), keyrefInfo, src, src),
        Arguments.of(
          "undefined key, href fallback",
          createKeyScope("bar", "foo.dita", null, null),
          keyrefInfo,
          srcWithHref,
          srcWithHref
        )
      );
    }

    static Stream<Arguments> noKeyHrefArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo",
        ATTRIBUTE_NAME_HREF,
        "base.dita",
        ATTRIBUTE_NAME_SCOPE,
        "peer",
        ATTRIBUTE_NAME_FORMAT,
        "html"
      );
      return Stream.of(
        Arguments.of(
          "key without href",
          createKeyScope("foo", null, null, null),
          keyrefInfo,
          src,
          Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo")
        ),
        Arguments.of(
          "key with empty href",
          createKeyScope("foo", "", null, null),
          keyrefInfo,
          src,
          Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo")
        )
      );
    }

    static Stream<Arguments> onlyHrefArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      return Stream.of(
        Arguments.of(
          "key href",
          createKeyScope("foo", "foo.dita", null, null),
          keyrefInfo,
          Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo"),
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita"
          )
        ),
        Arguments.of(
          "key href with fragment",
          createKeyScope("foo", "foo.dita#root-id", null, null),
          keyrefInfo,
          Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo"),
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita#root-id"
          )
        ),
        Arguments.of(
          "key href, keyref with element id",
          createKeyScope("foo", "foo.dita", null, null),
          keyrefInfo,
          Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo/element-id"),
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo/element-id",
            ATTRIBUTE_NAME_HREF,
            "foo.dita#topic-id/element-id"
          )
        ),
        Arguments.of(
          "key href with fragment, keyref with element id",
          createKeyScope("foo", "foo.dita#root-id", null, null),
          keyrefInfo,
          Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo/element-id"),
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo/element-id",
            ATTRIBUTE_NAME_HREF,
            "foo.dita#root-id/element-id"
          )
        )
      );
    }

    static Stream<Arguments> overrideHrefArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo",
        ATTRIBUTE_NAME_HREF,
        "base.dita"
      );
      return Stream.of(
        Arguments.of(
          "override href",
          createKeyScope("foo", "foo.dita", null, null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita"
          )
        ),
        Arguments.of(
          "override href, key format ditamap",
          createKeyScope("foo", "foo.dita", "ditamap", null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_FORMAT,
            "ditamap"
          )
        ),
        Arguments.of(
          "override href, key scope peer",
          createKeyScope("foo", "foo.dita", null, "peer"),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_SCOPE,
            "peer"
          )
        )
      );
    }

    static Stream<Arguments> overrideScopeArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo",
        ATTRIBUTE_NAME_HREF,
        "base.dita",
        ATTRIBUTE_NAME_SCOPE,
        "peer"
      );
      return Stream.of(
        Arguments.of(
          "override scope, key scope local",
          createKeyScope("foo", "foo.dita", null, "local"),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_SCOPE,
            "local"
          )
        ),
        Arguments.of(
          "override scope, key scope peer",
          createKeyScope("foo", "foo.dita", null, "peer"),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_SCOPE,
            "peer"
          )
        ),
        Arguments.of(
          "override scope, key scope external",
          createKeyScope("foo", "foo.dita", null, "external"),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_SCOPE,
            "external"
          )
        )
      );
    }

    static Stream<Arguments> overrideFormatArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo",
        ATTRIBUTE_NAME_HREF,
        "base.dita",
        ATTRIBUTE_NAME_FORMAT,
        "dita"
      );
      return Stream.of(
        Arguments.of(
          "override format, key format ditamap",
          createKeyScope("foo", "foo.dita", "ditamap", null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_FORMAT,
            "ditamap"
          )
        ),
        Arguments.of(
          "override format, key format html",
          createKeyScope("foo", "foo.dita", "html", null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_XREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_FORMAT,
            "html"
          )
        )
      );
    }

    static Stream<Arguments> topicrefArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(MAP_TOPICREF, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(ATTRIBUTE_NAME_CLASS, MAP_TOPICREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo");
      return Stream.of(
        Arguments.of(
          "topicref, key href",
          createKeyScope("foo", "foo.dita", null, null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            MAP_TOPICREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita"
          )
        ),
        Arguments.of(
          "topicref, key format ditamap",
          createKeyScope("foo", "foo.dita", "ditamap", null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            MAP_TOPICREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_FORMAT,
            "ditamap"
          )
        ),
        Arguments.of(
          "topicref, key scope peer",
          createKeyScope("foo", "foo.dita", null, "peer"),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            MAP_TOPICREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.dita",
            ATTRIBUTE_NAME_SCOPE,
            "peer"
          )
        ),
        Arguments.of(
          "topicref, key copy-to",
          createKeyScope("foo", "foo.dita", null, null, "foo-copy-to.dita"),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            MAP_TOPICREF.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo-copy-to.dita",
            ATTRIBUTE_NAME_COPY_TO,
            "foo-copy-to.dita"
          )
        )
      );
    }

    static Stream<Arguments> imageArgs() {
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_IMAGE, ATTRIBUTE_NAME_HREF, false, true);
      var src = Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_IMAGE.toString(), ATTRIBUTE_NAME_KEYREF, "foo");
      return Stream.of(
        Arguments.of(
          "image",
          createKeyScope("foo", "foo.svg", "image", null),
          keyrefInfo,
          src,
          Map.of(
            ATTRIBUTE_NAME_CLASS,
            TOPIC_IMAGE.toString(),
            ATTRIBUTE_NAME_KEYREF,
            "foo",
            ATTRIBUTE_NAME_HREF,
            "foo.svg",
            ATTRIBUTE_NAME_FORMAT,
            "image"
          )
        )
      );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(
      {
        "noKeyArgs",
        "noKeyHrefArgs",
        "onlyHrefArgs",
        "overrideHrefArgs",
        "overrideScopeArgs",
        "overrideFormatArgs",
        "topicrefArgs",
        "imageArgs",
        "multipleKeyrefAttributesArgs",
      }
    )
    void testProcessElement(
      String ignore,
      KeyScope keyScope,
      KeyrefParser.KeyrefInfo currentElement,
      Map<String, String> src,
      Map<String, String> exp
    ) {
      parser.setKeyDefinition(keyScope);

      var act = parser.processElement(fromMap(src), currentElement);

      assertEquals(exp, toMap(act));
    }

    static Stream<Arguments> normalProcessingRoleArgs() {
      var xref = Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo");
      var resourceOnly = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo",
        ATTRIBUTE_NAME_PROCESSING_ROLE,
        ATTR_PROCESSING_ROLE_VALUE_RESOURCE_ONLY
      );
      return Stream.of(
        Arguments.of(
          "normal role",
          createKeyScope("foo", "foo.dita", null, null),
          xref,
          Set.of(URI.create("file:/foo.dita"))
        ),
        Arguments.of("resource-only role", createKeyScope("foo", "foo.dita", null, null), resourceOnly, Set.of()),
        Arguments.of("non-DITA target", createKeyScope("foo", "foo.dita", "html", null), xref, Set.of()),
        Arguments.of("undefined key", createKeyScope("bar", "foo.dita", null, null), xref, Set.of())
      );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("normalProcessingRoleArgs")
    void testNormalProcessingRoleSet(String ignore, KeyScope keyScope, Map<String, String> src, Set<URI> exp) {
      parser.setKeyDefinition(keyScope);
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);

      parser.processElement(fromMap(src), keyrefInfo);

      assertEquals(exp, parser.getNormalProcessingRoleSet());
    }

    @Test
    void testCopyTo() {
      try {
        var tempDir = Path.of("").toFile().getAbsoluteFile();
        parser.setJob(
          new Job(
            tempDir,
            new CacheStore(tempDir, new XMLUtils()) {
              @Override
              public boolean exists(URI uri) {
                return false;
              }
            }
          )
        );
      } catch (IOException e) {
        throw new RuntimeException(e);
      }

      var keyScope = createKeyScope("foo", "foo.dita", null, null, "foo-copy-to.dita");
      parser.setKeyDefinition(keyScope);
      var src = Map.of(ATTRIBUTE_NAME_CLASS, TOPIC_XREF.toString(), ATTRIBUTE_NAME_KEYREF, "foo/element-id");
      var currentElement = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);
      var act = parser.processElement(fromMap(src), currentElement);

      var exp = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_XREF.toString(),
        ATTRIBUTE_NAME_KEYREF,
        "foo/element-id",
        ATTRIBUTE_NAME_HREF,
        "foo-copy-to.dita#topic-id/element-id"
      );
      assertEquals(exp, toMap(act));
    }

    // Regression test for #4068: key references into a peer map key scope should log DOTJ091I
    @Test
    void testPeerMapKeyref() throws IOException {
      TestUtils.copy(srcDir, tempDir);
      var keyScope = readKeyMap(Paths.get("peer-scope.ditamap"));
      var logger = new TestUtils.CachingLogger();
      parser.setLogger(logger);
      var keyrefInfo = new KeyrefParser.KeyrefInfo(TOPIC_XREF, ATTRIBUTE_NAME_HREF, false, true);

      parser.setKeyDefinition(keyScope);
      for (var keyref : List.of("peer.key", "peer.inner.key", "local.nested.key", "local.key", "missing.key")) {
        parser.processElement(fromMap(Map.of(ATTRIBUTE_NAME_KEYREF, keyref)), keyrefInfo);
      }
      parser.setKeyDefinition(keyScope.getChildScope("local"));
      parser.processElement(fromMap(Map.of(ATTRIBUTE_NAME_KEYREF, "peer.key")), keyrefInfo);

      var act = logger.getMessages().stream().map(m -> m.message().substring(1, 9)).toList();
      assertEquals(List.of("DOTJ091I", "DOTJ091I", "DOTJ091I", "DOTJ047I", "DOTJ047I", "DOTJ091I"), act);
    }

    static Stream<Arguments> multipleKeyrefAttributesArgs() {
      var datakeyrefFirst = new LinkedHashMap<String, String>();
      datakeyrefFirst.put(ATTRIBUTE_NAME_DATAKEYREF, ATTRIBUTE_NAME_DATA);
      datakeyrefFirst.put(ATTRIBUTE_NAME_CODEBASEKEYREF, ATTRIBUTE_NAME_CODEBASE);
      var codebasekeyrefFirst = new LinkedHashMap<String, String>();
      codebasekeyrefFirst.put(ATTRIBUTE_NAME_CODEBASEKEYREF, ATTRIBUTE_NAME_CODEBASE);
      codebasekeyrefFirst.put(ATTRIBUTE_NAME_DATAKEYREF, ATTRIBUTE_NAME_DATA);
      var src = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_OBJECT.toString(),
        ATTRIBUTE_NAME_DATAKEYREF,
        "foo",
        ATTRIBUTE_NAME_CODEBASEKEYREF,
        "bar"
      );
      var onlyKeyref = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_OBJECT.toString(),
        ATTRIBUTE_NAME_DATAKEYREF,
        "foo",
        ATTRIBUTE_NAME_CODEBASEKEYREF,
        "bar",
        ATTRIBUTE_NAME_DATA,
        "foo.dita"
      );
      var bothKeys = Map.of(
        ATTRIBUTE_NAME_CLASS,
        TOPIC_OBJECT.toString(),
        ATTRIBUTE_NAME_DATAKEYREF,
        "foo",
        ATTRIBUTE_NAME_CODEBASEKEYREF,
        "bar",
        ATTRIBUTE_NAME_DATA,
        "foo.dita",
        ATTRIBUTE_NAME_CODEBASE,
        "bar.dita"
      );
      var fooKey = createKeyScope("foo", "foo.dita", null, null);
      var bothScope = KeyScope.merge(fooKey, createKeyScope("bar", "bar.dita", null, null));
      return Stream.of(
        Arguments.of(
          "datakeyref and codebasekeyref, both defined",
          bothScope,
          new KeyrefParser.KeyrefInfo(TOPIC_OBJECT, datakeyrefFirst, false, true),
          src,
          bothKeys
        ),
        Arguments.of(
          "datakeyref and codebasekeyref, codebasekeyref undefined",
          fooKey,
          new KeyrefParser.KeyrefInfo(TOPIC_OBJECT, datakeyrefFirst, false, true),
          src,
          onlyKeyref
        ),
        Arguments.of(
          "codebasekeyref and datakeyref, codebasekeyref undefined",
          fooKey,
          new KeyrefParser.KeyrefInfo(TOPIC_OBJECT, codebasekeyrefFirst, false, true),
          src,
          onlyKeyref
        )
      );
    }

    private static KeyScope createKeyScope(String keys, String href, String format, String scope) {
      return createKeyScope(keys, href, format, scope, null);
    }

    private static KeyScope createKeyScope(String keys, String href, String format, String scope, String copyTo) {
      try {
        var dest = new XdmDestination();
        var push = xmlUtils.getProcessor().newPush(dest);
        var doc = push.document(true);
        var child = doc
          .element(MAPGROUP_D_KEYDEF.localName)
          .attribute(ATTRIBUTE_NAME_CLASS, MAPGROUP_D_KEYDEF.toString())
          .attribute(ATTRIBUTE_NAME_KEYS, keys);
        if (href != null) {
          child.attribute(ATTRIBUTE_NAME_HREF, href);
        }
        if (format != null) {
          child.attribute(ATTRIBUTE_NAME_FORMAT, format);
        }
        if (scope != null) {
          child.attribute(ATTRIBUTE_NAME_SCOPE, scope);
        }
        if (copyTo != null) {
          child.attribute(ATTRIBUTE_NAME_COPY_TO, copyTo);
        }
        doc.close();
        var elem = dest.getXdmNode().select(Steps.child()).firstItem();
        var keyDef = new KeyDef(
          keys,
          copyTo != null ? URI.create(copyTo) : href != null ? URI.create(href) : null,
          scope,
          format,
          URI.create("file:/bar.dita"),
          elem,
          2
        );
        return new KeyScope(ROOT_ID, null, Map.of(keyDef.keys, keyDef), List.of());
      } catch (SaxonApiException e) {
        throw new RuntimeException(e);
      }
    }

    private static Map<String, String> toMap(Attributes atts) {
      var res = new HashMap<String, String>();
      var len = atts.getLength();
      for (int i = 0; i < len; i++) {
        res.put(atts.getLocalName(i), atts.getValue(i));
      }
      return res;
    }

    private static Attributes fromMap(Map<String, String> atts) {
      var res = new XMLUtils.AttributesBuilder();
      atts.forEach(res::add);
      return res.build();
    }
  }

  private KeyScope readKeyMap(final Path map) {
    KeyrefReader reader = new KeyrefReader();
    final URI keyMapFile = tempDir.toPath().resolve(map).toUri();
    final XdmNode document = parse(keyMapFile);

    reader.read(keyMapFile, document);

    return reader.getKeyDefinition();
  }

  private XdmNode parse(final URI in) {
    try {
      final StreamSource source = new StreamSource(in.toString());
      source.setSystemId(in.toString());
      return xmlUtils.getProcessor().newDocumentBuilder().build(source);
    } catch (SaxonApiException e) {
      throw new RuntimeException(e);
    }
  }
}
