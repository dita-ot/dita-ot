/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2016 Jarno Elovirta
 *
 *  See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.module;

import static java.net.URI.create;
import static java.util.Collections.*;
import static org.dita.dost.TestUtils.assertXMLEqual;
import static org.dita.dost.TestUtils.createTempDir;
import static org.dita.dost.util.Constants.ANT_INVOKER_PARAM_RESOURCES;
import static org.dita.dost.util.Constants.ATTRIBUTE_NAME_HREF;
import static org.dita.dost.util.Constants.MAP_TOPICREF;
import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.stream.StreamSource;
import net.sf.saxon.event.Receiver;
import net.sf.saxon.s9api.DOMDestination;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XdmDestination;
import net.sf.saxon.s9api.XdmNode;
import net.sf.saxon.s9api.streams.Predicates;
import net.sf.saxon.s9api.streams.Steps;
import net.sf.saxon.serialize.SerializationProperties;
import net.sf.saxon.trans.XPathException;
import org.dita.dost.TestUtils;
import org.dita.dost.TestUtils.TestLogger;
import org.dita.dost.module.KeyrefModule.ResolveTask;
import org.dita.dost.pipeline.PipelineHashIO;
import org.dita.dost.store.StreamStore;
import org.dita.dost.util.Job;
import org.dita.dost.util.Job.FileInfo;
import org.dita.dost.util.Job.FileInfo.Builder;
import org.dita.dost.util.KeyDef;
import org.dita.dost.util.KeyScope;
import org.dita.dost.util.XMLUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;

public class KeyrefModuleTest {

  private static final File baseDir = TestUtils.getResourceDir(KeyrefModuleTest.class);
  private static final URI subMap = new File(baseDir, "src" + File.separator + "submap.ditamap").toURI();
  private static final File expDir = new File(baseDir, "exp");

  private final DocumentBuilder b;
  private File tempDir;
  private KeyrefModule module;
  private Job job;
  private FileInfo inputMapFileInfo;
  private final XMLUtils xmlUtils = new XMLUtils();

  public KeyrefModuleTest() throws ParserConfigurationException {
    final DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
    documentBuilderFactory.setNamespaceAware(true);
    b = documentBuilderFactory.newDocumentBuilder();
  }

  @BeforeEach
  public void setUp() throws IOException {
    tempDir = createTempDir(KeyrefModuleTest.class);

    module = new KeyrefModule();
    job = new Job(tempDir, new StreamStore(tempDir, new XMLUtils()));
    job.setInputDir(new File(baseDir, "src").toURI());
    job.setInputMap(URI.create("test.ditamap"));
    job.add(
      new Job.FileInfo.Builder()
        .uri(URI.create("submap.ditamap"))
        .src(new File(baseDir, "src" + File.separator + "submap.ditamap").toURI())
        .result(new File(baseDir, "src" + File.separator + "submap.ditamap").toURI())
        .format("ditamap")
        .hasKeyref(true)
        .build()
    );
    job.add(
      new FileInfo.Builder()
        .uri(URI.create("topic.dita"))
        .src(new File(baseDir, "src" + File.separator + "topic.dita").toURI())
        .result(new File(baseDir, "src" + File.separator + "topic.dita").toURI())
        .format("dita")
        .hasKeyref(true)
        .build()
    );
    job.add(
      new FileInfo.Builder()
        .uri(URI.create("res.dita"))
        .src(new File(baseDir, "src" + File.separator + "res.dita").toURI())
        .result(new File(baseDir, "src" + File.separator + "res.dita").toURI())
        .format("dita")
        .hasKeyref(true)
        .build()
    );
    job.add(
      new FileInfo.Builder()
        .uri(URI.create("res.png"))
        .src(new File(baseDir, "src" + File.separator + "res.png").toURI())
        .result(new File(baseDir, "src" + File.separator + "res.png").toURI())
        .format("png")
        .hasKeyref(true)
        .build()
    );
    module.setJob(job);
    module.setLogger(new TestLogger());
  }

  @AfterEach
  public void tearDown() throws IOException {
    TestUtils.forceDelete(tempDir);
  }

  @Test
  public void testAdjustResourceRenames() {
    final KeyScope scope = new KeyScope(
      "scope",
      "scope",
      Map.of("key", new KeyDef("key", create("target.dita"), null, null, null, null, 1)),
      emptyList()
    );
    final List<ResolveTask> src = singletonList(
      new ResolveTask(
        scope,
        new Builder().uri(create("target.dita")).build(),
        new Builder().uri(create("target-1.dita")).build()
      )
    );
    final List<ResolveTask> act = module.adjustResourceRenames(src);

    final KeyScope exp = new KeyScope(
      "scope",
      "scope",
      Map.of("key", new KeyDef("key", create("target-1.dita"), null, null, null, null, 1)),
      emptyList()
    );

    assertEquals(exp, act.get(0).scope());
  }

  @Test
  public void testRewriteScopeTargets() {
    final KeyScope src = new KeyScope(
      "scope",
      "scope",
      Map.of(
        "key",
        new KeyDef("key", create("target.dita"), null, null, null, null, 1),
        "element",
        new KeyDef("element", create("target.dita#target/element"), null, null, null, null, 1)
      ),
      emptyList()
    );
    final Map<URI, URI> rewrites = Map.of(create("target.dita"), create("target-1.dita"));
    final KeyScope act = module.rewriteScopeTargets(src, rewrites);

    final KeyScope exp = new KeyScope(
      "scope",
      "scope",
      Map.of(
        "key",
        new KeyDef("key", create("target-1.dita"), null, null, null, null, 1),
        "element",
        new KeyDef("element", create("target-1.dita#target/element"), null, null, null, null, 1)
      ),
      emptyList()
    );

    assertEquals(exp, act);
  }

  @Test
  public void testWalkMap() throws IOException, SAXException, XPathException {
    inputMapFileInfo =
      new Builder()
        .uri(create("test.ditamap"))
        .src(new File(baseDir, "src" + File.separator + "test.ditamap").toURI())
        .result(new File(baseDir, "src" + File.separator + "test.ditamap").toURI())
        .format("ditamap")
        .isInput(true)
        .build();
    job.add(inputMapFileInfo);

    final XdmNode src = parse(inputMapFileInfo.src());
    final KeyScope childScope = new KeyScope(
      "A",
      "A",
      Map.of(
        "VAR",
        new KeyDef("VAR", null, "local", "dita", inputMapFileInfo.src(), null, 1),
        "A.VAR",
        new KeyDef("VAR", null, "local", "dita", inputMapFileInfo.src(), null, 1)
      ),
      emptyList()
    );
    final KeyScope keyScope = new KeyScope(
      "#root",
      null,
      Map.of(
        "VAR",
        new KeyDef("VAR", null, "local", "dita", inputMapFileInfo.src(), null, 1),
        "A.VAR",
        new KeyDef("VAR", null, "local", "dita", inputMapFileInfo.src(), null, 1)
      ),
      singletonList(childScope)
    );
    final List<ResolveTask> res = new ArrayList<>();
    final XdmDestination destination = new XdmDestination();
    final Receiver receiver = destination.getReceiver(
      xmlUtils.getProcessor().getUnderlyingConfiguration().makePipelineConfiguration(),
      new SerializationProperties()
    );
    receiver.open();
    module.walkMap(inputMapFileInfo, src, singletonList(keyScope), res, receiver);
    receiver.close();

    final Document exp = b.parse(new File(baseDir, "exp" + File.separator + "test.ditamap"));

    final ResolveTask subMapTask = res.stream().filter(r -> r.in().src().equals(subMap)).findFirst().get();
    assertEquals(subMapTask.scope(), childScope);

    final Document act = toDocument(destination.getXdmNode());
    assertXMLEqual(exp, act);
  }

  @Test
  public void testWalkMapAndRewriteKeydefHref()
    throws ParserConfigurationException, IOException, SAXException, URISyntaxException, XPathException {
    inputMapFileInfo =
      new Builder()
        .uri(create("test2.ditamap"))
        .src(new File(baseDir, "src" + File.separator + "test2.ditamap").toURI())
        .result(new File(baseDir, "src" + File.separator + "test2.ditamap").toURI())
        .format("ditamap")
        .isInput(true)
        .build();
    job.add(inputMapFileInfo);
    final XdmNode act = parse(inputMapFileInfo.src());
    final KeyScope childScope1 = new KeyScope(
      "A",
      "A",
      Map.of(
        "VAR",
        new KeyDef("VAR", new URI("topic.dita"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "A.VAR",
        new KeyDef("A.VAR", new URI("topic.dita"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "A.VAR2",
        new KeyDef("A.VAR2", new URI("res.dita"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "A.VAR3",
        new KeyDef("A.VAR3", new URI("res.png"), "local", "png", inputMapFileInfo.src(), null, 1)
      ),
      EMPTY_LIST
    );
    final KeyScope childScope2 = new KeyScope(
      "B",
      "B",
      Map.of(
        "VAR",
        new KeyDef("VAR", new URI("topic.dita"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "B.VAR",
        new KeyDef("B.VAR", new URI("topic.dita"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "B.VAR2",
        new KeyDef("B.VAR2", new URI("res.dita"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "B.VAR3",
        new KeyDef("B.VAR3", new URI("res.png"), "local", "png", inputMapFileInfo.src(), null, 1)
      ),
      EMPTY_LIST
    );
    final KeyScope keyScope = new KeyScope("#root", null, new HashMap<>(), Arrays.asList(childScope1, childScope2));
    final List<ResolveTask> res = new ArrayList<>();
    final XdmDestination destination = new XdmDestination();
    final Receiver receiver = destination.getReceiver(
      xmlUtils.getProcessor().getUnderlyingConfiguration().makePipelineConfiguration(),
      new SerializationProperties()
    );
    receiver.open();
    module.walkMap(inputMapFileInfo, act, singletonList(keyScope), res, receiver);
    receiver.close();

    ResolveTask task = res.get(0);
    assertEquals("topic.dita", task.in().file().toString());
    assertNull(task.scope().name());

    task = res.get(1);
    assertEquals("topic.dita", task.in().file().toString());
    assertEquals("A", task.scope().name());
    KeyDef keyDef = task.scope().keyDefinition().get("VAR");
    assertEquals(new URI("topic.dita"), keyDef.href);
    keyDef = task.scope().keyDefinition().get("A.VAR");
    assertEquals(new URI("topic-1.dita"), keyDef.href);

    task = res.get(3);
    assertEquals("res.png", task.in().file().toString());
    assertEquals("A", task.scope().name());
    keyDef = task.scope().keyDefinition().get("A.VAR3");
    assertEquals(new URI("res.png"), keyDef.href);

    task = res.get(4);
    assertEquals("topic.dita", task.in().file().toString());
    assertEquals("B", task.scope().name());
    keyDef = task.scope().keyDefinition().get("VAR");
    assertEquals(new URI("topic.dita"), keyDef.href);
    keyDef = task.scope().keyDefinition().get("B.VAR");
    assertEquals(new URI("topic-2.dita"), keyDef.href);

    task = res.get(5);
    assertEquals("res.dita", task.in().file().toString());
    assertEquals("B", task.scope().name());
    keyDef = task.scope().keyDefinition().get("B.VAR2");
    assertEquals(new URI("res-1.dita"), keyDef.href);

    task = res.get(6);
    assertEquals("res.png", task.in().file().toString());
    assertEquals("B", task.scope().name());
    keyDef = task.scope().keyDefinition().get("B.VAR3");
    assertEquals(new URI("res.png"), keyDef.href);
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

  private Document toDocument(final XdmNode node) {
    try {
      final DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
      documentBuilderFactory.setNamespaceAware(true);
      final Document document = documentBuilderFactory.newDocumentBuilder().newDocument();
      final DOMDestination destination = new DOMDestination(document);
      final Receiver receiver = destination.getReceiver(
        xmlUtils.getProcessor().getUnderlyingConfiguration().makePipelineConfiguration(),
        new SerializationProperties()
      );
      receiver.open();
      receiver.append(node.getUnderlyingNode());
      receiver.close();
      return document;
    } catch (XPathException | ParserConfigurationException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  public void testWalkMapAndRewriteKeydefHrefKeepAnchor() throws URISyntaxException, XPathException {
    inputMapFileInfo =
      new Builder()
        .uri(create("test3.ditamap"))
        .src(new File(baseDir, "src" + File.separator + "test3.ditamap").toURI())
        .result(new File(baseDir, "src" + File.separator + "test3.ditamap").toURI())
        .format("ditamap")
        .isInput(true)
        .build();
    job.add(inputMapFileInfo);
    final XdmNode act = parse(inputMapFileInfo.src());
    final KeyScope childScope1 = new KeyScope(
      "A",
      "A",
      Map.of(
        "VAR",
        new KeyDef("VAR", new URI("topic.dita#abc"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "A.VAR",
        new KeyDef("A.VAR", new URI("topic.dita#abc"), "local", "dita", inputMapFileInfo.src(), null, 1)
      ),
      EMPTY_LIST
    );
    final KeyScope childScope2 = new KeyScope(
      "B",
      "B",
      Map.of(
        "VAR",
        new KeyDef("VAR", new URI("topic.dita#abc"), "local", "dita", inputMapFileInfo.src(), null, 1),
        "B.VAR",
        new KeyDef("B.VAR", new URI("topic.dita#abc"), "local", "dita", inputMapFileInfo.src(), null, 1)
      ),
      EMPTY_LIST
    );
    final KeyScope keyScope = new KeyScope("#root", null, new HashMap<>(), Arrays.asList(childScope1, childScope2));
    final List<ResolveTask> res = new ArrayList<>();
    final XdmDestination destination = new XdmDestination();
    final Receiver receiver = destination.getReceiver(
      xmlUtils.getProcessor().getUnderlyingConfiguration().makePipelineConfiguration(),
      new SerializationProperties()
    );
    receiver.open();
    module.walkMap(inputMapFileInfo, act, singletonList(keyScope), res, receiver);
    receiver.close();

    XdmNode node = destination.getXdmNode();

    assertTrue(
      node
        .select(
          Steps
            .descendant(MAP_TOPICREF.matcher())
            .where(Predicates.attributeEq(ATTRIBUTE_NAME_HREF, "topic-1.dita#abc"))
        )
        .exists()
    );
    assertTrue(
      node
        .select(
          Steps
            .descendant(MAP_TOPICREF.matcher())
            .where(Predicates.attributeEq(ATTRIBUTE_NAME_HREF, "topic-2.dita#abc"))
        )
        .exists()
    );
  }

  @Test
  public void testNoNPEPeerMap() throws URISyntaxException, XPathException {
    inputMapFileInfo =
      new Builder()
        .uri(create("test4.ditamap"))
        .src(new File(baseDir, "src" + File.separator + "test4.ditamap").toURI())
        .result(new File(baseDir, "src" + File.separator + "test4.ditamap").toURI())
        .format("ditamap")
        .isInput(true)
        .build();
    job.add(inputMapFileInfo);
    final XdmNode act = parse(inputMapFileInfo.src());
    Map<String, KeyDef> defsMap = new HashMap<>();
    defsMap.put("Tool", new KeyDef("Tool", null, "local", "dita", inputMapFileInfo.src(), null, 1));

    KeyScope submap1 = new KeyScope("submap", "mapref[6]map[6].submap", defsMap, List.of());
    KeyScope submap2 = new KeyScope("submap", "submap[8]map[6].submap", defsMap, List.of());

    final KeyScope keyScope = new KeyScope("#root", null, defsMap, Arrays.asList(submap1, submap2));
    final List<ResolveTask> res = new ArrayList<>();
    final XdmDestination destination = new XdmDestination();
    final Receiver receiver = destination.getReceiver(
      xmlUtils.getProcessor().getUnderlyingConfiguration().makePipelineConfiguration(),
      new SerializationProperties()
    );
    receiver.open();
    module.walkMap(inputMapFileInfo, act, singletonList(keyScope), res, receiver);
    receiver.close();

    XdmNode node = destination.getXdmNode();
    assertNotNull(node);
  }

  @Test
  public void execute_resolvesKeysInTopicReferencedOnlyWithCopyTo() throws Exception {
    writeTempFile(
      "map.ditamap",
      """
      <map class="- map/map ">
        <keydef class="+ map/topicref mapgroup-d/keydef " keys="product" processing-role="resource-only">
          <topicmeta class="- map/topicmeta ">
            <keywords class="- topic/keywords "><keyword class="- topic/keyword ">Widget</keyword></keywords>
          </topicmeta>
        </keydef>
        <topicref class="- map/topicref " href="source.dita" copy-to="copy.dita"/>
      </map>"""
    );
    writeTempFile(
      "source.dita",
      """
      <topic class="- topic/topic " id="source">
        <title class="- topic/title "><ph class="- topic/ph " keyref="product"/></title>
      </topic>"""
    );
    final Job copyToJob = new Job(tempDir, new StreamStore(tempDir, xmlUtils));
    copyToJob.setInputDir(tempDir.toURI());
    copyToJob.setInputMap(create("map.ditamap"));
    copyToJob.add(tempFileInfo("map.ditamap", "ditamap").isInput(true).build());
    copyToJob.add(tempFileInfo("source.dita", "dita").hasKeyref(true).build());
    module.setJob(copyToJob);
    module.setXmlUtils(xmlUtils);

    module.execute(new PipelineHashIO());

    final Document act = b.parse(new File(tempDir, "source.dita"));
    assertEquals("Widget", act.getElementsByTagName("ph").item(0).getTextContent());
  }

  private void writeTempFile(final String name, final String content) throws IOException {
    Files.writeString(tempDir.toPath().resolve(name), content);
  }

  private Builder tempFileInfo(final String name, final String format) {
    final URI file = new File(tempDir, name).toURI();
    return new Builder().uri(create(name)).src(file).result(file).format(format);
  }

  @Test
  public void execute_firstResourceMapDefinesKey() throws Exception {
    final List<String> resources = List.of("first.ditamap", "second.ditamap");

    assertEquals("first.ditamap", resolveWithResourceMaps(resources, resources));
    assertEquals("second.ditamap", resolveWithResourceMaps(resources, List.of("second.ditamap", "first.ditamap")));
  }

  @Test
  public void execute_ignoresKeysOfMapThatIsNotListedAsResource() throws Exception {
    assertEquals("", resolveWithResourceMaps(List.of("submap.ditamap"), List.of("other.ditamap")));
  }

  /**
   * Resolve a key reference in a topic when each resource map defines the key with its own file name as the value.
   *
   * @param resourceMaps maps marked as resources in the job
   * @param resources    maps in the {@code resources} parameter
   * @return resolved text
   */
  private String resolveWithResourceMaps(final List<String> resourceMaps, final List<String> resources)
    throws Exception {
    final Job resourceJob = new Job(tempDir, new StreamStore(tempDir, xmlUtils));
    resourceJob.setInputDir(tempDir.toURI());
    resourceJob.setInputMap(create("map.ditamap"));
    writeFile(
      "map.ditamap",
      """
      <map class="- map/map "><topicref class="- map/topicref " href="topic.dita"/></map>"""
    );
    resourceJob.add(createFileInfo("map.ditamap", "ditamap").isInput(true).build());
    writeFile(
      "topic.dita",
      """
      <topic class="- topic/topic " id="topic">
        <title class="- topic/title "><ph class="- topic/ph " keyref="key"/></title>
      </topic>"""
    );
    resourceJob.add(createFileInfo("topic.dita", "dita").hasKeyref(true).build());
    for (final String resourceMap : resourceMaps) {
      writeFile(
        resourceMap,
        """
        <map class="- map/map ">
          <keydef class="+ map/topicref mapgroup-d/keydef " keys="key" processing-role="resource-only">
            <topicmeta class="- map/topicmeta ">
              <keywords class="- topic/keywords "><keyword class="- topic/keyword ">%s</keyword></keywords>
            </topicmeta>
          </keydef>
        </map>""".formatted(
            resourceMap
          )
      );
      resourceJob.add(createFileInfo(resourceMap, "ditamap").isInputResource(true).build());
    }
    final KeyrefModule keyrefModule = new KeyrefModule();
    keyrefModule.setLogger(new TestLogger(false));
    keyrefModule.setJob(resourceJob);
    keyrefModule.setXmlUtils(xmlUtils);
    final PipelineHashIO input = new PipelineHashIO();
    input.setAttribute(
      ANT_INVOKER_PARAM_RESOURCES,
      resources
        .stream()
        .map(resource -> new File(tempDir, resource).getAbsolutePath())
        .collect(Collectors.joining(File.pathSeparator))
    );

    keyrefModule.execute(input);

    final Document act = b.parse(new File(tempDir, "topic.dita"));
    return act.getElementsByTagName("ph").item(0).getTextContent();
  }

  private void writeFile(final String name, final String content) throws IOException {
    Files.writeString(tempDir.toPath().resolve(name), content);
  }

  private Builder createFileInfo(final String name, final String format) {
    final URI file = new File(tempDir, name).toURI();
    return new Builder().uri(create(name)).src(file).result(file).format(format);
  }
}
