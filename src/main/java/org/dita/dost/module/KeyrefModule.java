/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2010 IBM Corporation
 *
 * See the accompanying LICENSE file for applicable license.

 */
package org.dita.dost.module;

import static java.util.stream.Collectors.toMap;
import static net.sf.saxon.s9api.streams.Steps.*;
import static net.sf.saxon.type.BuiltInAtomicType.STRING;
import static org.dita.dost.reader.GenListModuleReader.isFormatDita;
import static org.dita.dost.util.Configuration.configuration;
import static org.dita.dost.util.Constants.*;
import static org.dita.dost.util.DitaUtils.isResourceOnly;
import static org.dita.dost.util.Job.FileInfo;
import static org.dita.dost.util.URLUtils.*;
import static org.dita.dost.util.XMLUtils.isDitaFormat;

import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import net.sf.saxon.event.NamespaceReducer;
import net.sf.saxon.event.PipelineConfiguration;
import net.sf.saxon.event.Receiver;
import net.sf.saxon.event.ReceiverOption;
import net.sf.saxon.expr.parser.Loc;
import net.sf.saxon.om.*;
import net.sf.saxon.s9api.*;
import net.sf.saxon.s9api.push.Container;
import net.sf.saxon.s9api.streams.Steps;
import net.sf.saxon.serialize.SerializationProperties;
import net.sf.saxon.trans.XPathException;
import org.dita.dost.exception.DITAOTException;
import org.dita.dost.module.reader.TempFileNameScheme;
import org.dita.dost.pipeline.AbstractPipelineInput;
import org.dita.dost.pipeline.AbstractPipelineOutput;
import org.dita.dost.reader.KeyrefReader;
import org.dita.dost.util.Job;
import org.dita.dost.util.KeyDef;
import org.dita.dost.util.KeyScope;
import org.dita.dost.writer.ConkeyrefFilter;
import org.dita.dost.writer.KeyrefParser;
import org.dita.dost.writer.TopicFragmentFilter;
import org.xml.sax.XMLFilter;

/**
 * Resolve key references in maps and topics.
 *
 * <p>Reads key definitions from the input map and resource maps into key scopes, and resolves {@code keyref} and
 * {@code conkeyref} in the files that have key references. A topic that is used in more than one key scope is
 * resolved once for each scope. The additional resolved topics are written to new files, and the map is updated to
 * refer to them.
 *
 * <p>Module parameters:
 *
 * <dl>
 *   <dt>{@code replace-keyref}</dt>
 *   <dd>If {@code true}, remove key reference attributes once resolution has been attempted and store their values
 *   in {@code dita-ot:orig-*} attributes. Default is {@code false}.</dd>
 * </dl>
 */
final class KeyrefModule extends AbstractPipelineModuleImpl {

  /** Module parameter: replace resolved keyref attributes with dita-ot:orig-keyref. */
  private static final String PARAM_REPLACE_KEYREF = "replace-keyref";
  //  /** Serialize key space. */
  //  private static final String PARAM_STORE_KEY_SPACE = "store-key-space";

  private TempFileNameScheme tempFileNameScheme;
  private boolean replaceKeyref;
  //  private boolean storeKeySpace;
  private KeyScope rootScope;
  final Set<URI> normalProcessingRole = new HashSet<>();
  final Map<URI, Integer> usage = new HashMap<>();

  @Override
  public void setJob(final Job job) {
    super.setJob(job);
    try {
      final String cls = Optional
        .ofNullable(job.getProperty("temp-file-name-scheme"))
        .orElse(configuration.get("temp-file-name-scheme"));
      tempFileNameScheme = (TempFileNameScheme) Class.forName(cls).newInstance();
    } catch (InstantiationException | IllegalAccessException | ClassNotFoundException e) {
      throw new RuntimeException(e);
    }
    tempFileNameScheme.setBaseDir(job.getInputDir());
  }

  @Override
  public void reset() {
    normalProcessingRole.clear();
    usage.clear();
  }

  private void init(AbstractPipelineInput input) {
    replaceKeyref = Boolean.parseBoolean(input.getAttribute(PARAM_REPLACE_KEYREF));
    //    storeKeySpace = Boolean.parseBoolean(input.getAttribute(PARAM_STORE_KEY_SPACE));
    if (fileInfoFilter == null) {
      fileInfoFilter =
        f ->
          f.format() == null ||
          f.format().equals(ATTR_FORMAT_VALUE_DITA) ||
          f.format().equals(ATTR_FORMAT_VALUE_DITAMAP);
    }
  }

  /**
   * Resolve key references in files that have them.
   *
   * <p>The key space is built from the input map and the resource maps. Resolution runs in this order:
   *
   * <ol>
   *   <li>Collect resolve tasks and rewrite the input map for topics that need a copy, see
   *   {@link #collectProcessingTopics}.</li>
   *   <li>Resolve tasks that write to a new file, i.e. copies.</li>
   *   <li>Resolve tasks that update the file in place.</li>
   * </ol>
   *
   * <p>Copies are made first because they read the topic as it was before key references were resolved in it.
   *
   * <p>Topics that are resolved as link targets with normal processing role are no longer marked resource-only in
   * the job configuration, and the job configuration is stored.
   *
   * @param input input parameters, see class description
   * @return always {@code null}
   * @throws DITAOTException if reading the maps or storing the job configuration fails
   */
  @Override
  public AbstractPipelineOutput execute(final AbstractPipelineInput input) throws DITAOTException {
    init(input);

    var hasKeyref = job.getFileInfo(fileInfoFilter).stream().anyMatch(FileInfo::hasKeyref);
    if (!hasKeyref) {
      return null;
    }

    // Read start map
    final KeyrefReader reader = new KeyrefReader();
    reader.setLogger(logger);
    reader.setXmlUtils(xmlUtils);
    final Job.FileInfo in = job.getFileInfo(FileInfo::isInput).iterator().next();
    final URI mapFile = in.uri();
    final XdmNode doc = readMap(in);
    logger.info("Reading {}", job.tempDirURI.resolve(mapFile));
    reader.read(job.tempDirURI.resolve(mapFile), doc);

    final KeyScope startScope = reader.getKeyDefinition();

    // Read resources maps
    final Collection<FileInfo> resourceMapFis = job.getFileInfo(fi ->
      fi.isInputResource() && Objects.equals(fi.format(), ATTR_FORMAT_VALUE_DITAMAP)
    );
    logger.warn("Reading root scope, is " + rootScope);
    if (rootScope == null) {
      rootScope =
        resourceMapFis
          .stream()
          .map(fi -> {
            try {
              final XdmNode d = readMap(fi);
              logger.info("Reading {}", job.tempDirURI.resolve(fi.uri()));
              final KeyrefReader r = new KeyrefReader();
              r.setLogger(logger);
              r.read(job.tempDirURI.resolve(fi.uri()), d);
              final KeyScope s = r.getKeyDefinition();
              logger.debug("Writing {}", job.tempDirURI.resolve(fi.uri()));
              writeMap(fi, d);
              return s;
            } catch (DITAOTException e) {
              throw new RuntimeException(e);
            }
          })
          .reduce(startScope, KeyScope::merge);
    } else {
      logger.warn("Reusing previous key space");
    }

    final Set<String> topicsInMap = doc
      .select(descendant(MAP_TOPICREF.matcher()).where(isDitaFormat()).then(attribute(ATTRIBUTE_NAME_HREF)))
      .map(node -> {
        final URI href = stripFragment(job.tempDirURI.resolve(mapFile).resolve(node.getStringValue()));
        return job.tempDirURI.relativize(href).toString();
      })
      .collect(Collectors.toSet());
    final Collection<FileInfo> resourceTopicsFis = job.getFileInfo(fi ->
      !topicsInMap.contains(fi.uri().toString()) &&
      (Objects.equals(fi.format(), ATTR_FORMAT_VALUE_DITA) || fi.format() == null)
    );
    final Collection<FileInfo> resourceFis = Stream
      .concat(resourceMapFis.stream(), resourceTopicsFis.stream())
      .toList();
    final List<ResolveTask> jobs = collectProcessingTopics(in, resourceFis, rootScope, doc);

    final Map<URI, String> topicIdCache = new ConcurrentHashMap<>();

    (parallel ? jobs.stream().parallel() : jobs.stream()).filter(r -> r.out != null)
      .forEach(r -> processFile(r, topicIdCache));

    (parallel ? jobs.stream().parallel() : jobs.stream()).filter(r -> r.out == null)
      .forEach(r -> processFile(r, topicIdCache));

    // Store job configuration updates
    for (final URI file : normalProcessingRole) {
      final FileInfo f = job.getFileInfo(file);
      if (f != null) {
        var b = FileInfo.builder(f).isResourceOnly(false);
        job.add(b.build());
      }
    }

    //    if (storeKeySpace) {
    //      var keySpaceFile = job.tempDirURI.resolve(".key-space.xml");
    //      logger.info("Writing " + keySpaceFile);
    //      try {
    //        job.getStore().writeDocument(writeKeyScope(rootScope), keySpaceFile);
    //      } catch (IOException e) {
    //        throw new DITAOTException("Failed to store key space: " + e.getMessage(), e);
    //      }
    //    }

    try {
      job.write();
    } catch (final IOException e) {
      throw new DITAOTException("Failed to store job state: " + e.getMessage(), e);
    }
    return null;
  }

  /**
   * Collect topics for key reference processing and modify map to reflect new file names.
   */
  private List<ResolveTask> collectProcessingTopics(
    final FileInfo map,
    final Collection<FileInfo> fis,
    final KeyScope rootScope,
    final XdmNode doc
  ) throws DITAOTException {
    assert doc.getNodeKind() == XdmNodeKind.DOCUMENT;
    final List<ResolveTask> res = new ArrayList<>();
    res.add(new ResolveTask(rootScope, map, null));

    Destination destination = null;
    try {
      final URI file = job.tempDirURI.resolve(map.uri());
      logger.debug("Writing {}", file);
      destination = job.getStore().getDestination(file);
      final PipelineConfiguration pipe = doc.getUnderlyingNode().getConfiguration().makePipelineConfiguration();
      final Receiver receiver = new NamespaceReducer(destination.getReceiver(pipe, new SerializationProperties()));
      receiver.open();
      walkMap(map, doc, Collections.singletonList(rootScope), res, receiver);
      receiver.close();
    } catch (final IOException | SaxonApiException | XPathException e) {
      throw new DITAOTException("Failed to write map: " + e.getMessage(), e);
    } finally {
      try {
        destination.close();
      } catch (SaxonApiException e) {
        throw new DITAOTException("Failed to write map: " + e.getMessage(), e);
      }
    }

    // Collect topics not in map and map itself
    for (final FileInfo f : fis) {
      if (!usage.containsKey(f.uri())) {
        res.add(processTopic(f, rootScope, f.isResourceOnly()));
      }
    }

    final List<ResolveTask> deduped = removeDuplicateResolveTargets(res);
    if (fileInfoFilter != null) {
      return adjustResourceRenames(
        deduped.stream().filter(rs -> fileInfoFilter.test(rs.in)).collect(Collectors.toList())
      );
    } else {
      return adjustResourceRenames(deduped);
    }
  }

  /**
   * Remove duplicate sources within the same scope
   */
  private List<ResolveTask> removeDuplicateResolveTargets(List<ResolveTask> renames) {
    return renames
      .stream()
      .collect(
        Collectors.groupingBy(
          rt -> rt.scope,
          Collectors.toMap(rt -> rt.in.uri(), Function.identity(), (rt1, rt2) -> rt1)
        )
      )
      .values()
      .stream()
      .flatMap(m -> m.values().stream())
      .collect(Collectors.toList());
  }

  /**
   * Adjust key targets per rewrites
   */
  List<ResolveTask> adjustResourceRenames(final List<ResolveTask> renames) {
    final Map<KeyScope, List<ResolveTask>> scopes = renames.stream().collect(Collectors.groupingBy(rt -> rt.scope));

    final List<ResolveTask> res = new ArrayList<>();
    for (final Map.Entry<KeyScope, List<ResolveTask>> group : scopes.entrySet()) {
      final KeyScope scope = group.getKey();
      final List<ResolveTask> tasks = group.getValue();
      final Map<URI, URI> rewrites = tasks
        .stream()
        // FIXME this should be filtered out earlier
        .filter(t -> t.out != null)
        .collect(toMap(t -> t.in.uri(), t -> t.out.uri()));
      final KeyScope resScope = rewriteScopeTargets(scope, rewrites);
      tasks.stream().map(t -> new ResolveTask(resScope, t.in, t.out)).forEach(res::add);
    }

    return res;
  }

  KeyScope rewriteScopeTargets(KeyScope scope, Map<URI, URI> rewrites) {
    final Map<String, KeyDef> newKeys = new HashMap<>();
    for (Map.Entry<String, KeyDef> key : scope.keyDefinition().entrySet()) {
      final KeyDef oldKey = key.getValue();
      URI href = oldKey.href;
      if (href != null && rewrites.containsKey(stripFragment(href))) {
        href = setFragment(rewrites.get(stripFragment(href)), href.getFragment());
      }
      final KeyDef newKey = new KeyDef(
        oldKey.keys,
        href,
        oldKey.scope,
        oldKey.format,
        oldKey.source,
        oldKey.element,
        oldKey.version
      );
      newKeys.put(key.getKey(), newKey);
    }
    return new KeyScope(
      scope.id(),
      scope.name(),
      newKeys,
      scope.childScopes().stream().map(c -> rewriteScopeTargets(c, rewrites)).collect(Collectors.toList())
    );
  }

  public void setKeyScope(KeyScope rootScope) {
    this.rootScope = rootScope;
  }

  /**
   * Tuple class for key reference processing info.
   */
  record ResolveTask(KeyScope scope, FileInfo in, FileInfo out) {
    public ResolveTask {
      Objects.requireNonNull(scope);
      Objects.requireNonNull(in);
    }
  }

  private QName getReferenceAttribute(final XdmNode elem) {
    assert elem.getNodeKind() == XdmNodeKind.ELEMENT;

    QName rewriteAttrName = new QName(ATTRIBUTE_NAME_COPY_TO);
    if (elem.getAttributeValue(rewriteAttrName) != null) {
      return rewriteAttrName;
    }

    rewriteAttrName = new QName(ATTRIBUTE_NAME_HREF);
    if (elem.getAttributeValue(rewriteAttrName) != null) {
      return rewriteAttrName;
    }

    if (SUBMAP.matches(elem)) {
      rewriteAttrName = new QName(DITA_OT_NS_PREFIX, DITA_OT_NS, "orig-href");
      if (elem.getAttributeValue(rewriteAttrName) != null) {
        return rewriteAttrName;
      }
    }

    return null;
  }

  /**
   * Recursively walk map collecting topics and rewriting topicrefs for duplicates.
   */
  void walkMap(
    final FileInfo map,
    final XdmNode node,
    final List<KeyScope> scope,
    final List<ResolveTask> res,
    final Receiver receiver
  ) throws XPathException {
    switch (node.getNodeKind()) {
      case ELEMENT -> {
        if (MAP_MAP.matches(node) || MAP_TOPICREF.matches(node)) {
          final List<KeyScope> ss = node.attribute(ATTRIBUTE_NAME_KEYSCOPE) != null
            ? Stream
              .of(node.attribute(ATTRIBUTE_NAME_KEYSCOPE).trim().split("\\s+"))
              .flatMap(keyscope -> scope.stream().map(s -> s.getChildScope(keyscope)))
              .filter(Objects::nonNull)
              .collect(Collectors.toList())
            : scope;
          final NodeInfo ni = node.getUnderlyingNode();
          AttributeMap atts = ni.attributes();
          final QName rewriteAttrName = getReferenceAttribute(node);
          if (rewriteAttrName != null) {
            URI referenceValue = toURI(node.getAttributeValue(rewriteAttrName));
            if (referenceValue != null) {
              for (final KeyScope s : ss) {
                final URI resolved = map.uri().resolve(referenceValue);
                final String fragment = resolved.getFragment();
                final URI href = stripFragment(resolved);
                final FileInfo fi = job.getFileInfo(href);
                if (fi != null && fi.hasKeyref()) {
                  final int count = usage.getOrDefault(fi.uri(), 0);
                  final Optional<ResolveTask> existing = res
                    .stream()
                    .filter(rt -> rt.scope.equals(s) && rt.in.uri().equals(fi.uri()))
                    .findAny();
                  if (count != 0 && existing.isPresent()) {
                    final ResolveTask resolveTask = existing.get();
                    if (resolveTask.out != null) {
                      referenceValue = tempFileNameScheme.generateTempFileName(resolveTask.out.result());
                      if (fragment != null && referenceValue.getFragment() == null) {
                        referenceValue = setFragment(referenceValue, fragment);
                      }
                    }
                  } else {
                    final ResolveTask resolveTask = processTopic(fi, s, isResourceOnly(node));
                    res.add(resolveTask);
                    final Integer used = usage.get(fi.uri());
                    if (used > 1) {
                      referenceValue = tempFileNameScheme.generateTempFileName(resolveTask.out.result());
                      fixKeyDefRefs(s, fi.uri(), referenceValue);
                      if (fragment != null && referenceValue.getFragment() == null) {
                        referenceValue = setFragment(referenceValue, fragment);
                      }
                    }
                  }
                }
              }
              atts =
                atts.put(
                  new AttributeInfo(
                    toNodeName(rewriteAttrName),
                    STRING,
                    referenceValue.toString(),
                    Loc.NONE,
                    ReceiverOption.NONE
                  )
                );
            }
          }
          receiver.startElement(
            NameOfNode.makeName(ni),
            ni.getSchemaType(),
            atts,
            ni.getAllNamespaces(),
            ni.saveLocation(),
            ReceiverOption.NONE
          );

          for (final XdmNode c : node.children()) {
            walkMap(map, c, ss, res, receiver);
          }

          receiver.endElement();
        } else {
          final NodeInfo ni = node.getUnderlyingNode();
          receiver.startElement(
            new FingerprintedQName(ni.getPrefix(), ni.getNamespaceUri(), ni.getLocalPart()),
            ni.getSchemaType(),
            ni.attributes(),
            ni.getAllNamespaces(),
            ni.saveLocation(),
            ReceiverOption.NONE
          );

          for (final XdmNode c : node.children()) {
            walkMap(map, c, scope, res, receiver);
          }

          receiver.endElement();
        }
      }
      case DOCUMENT -> {
        receiver.startDocument(0);
        for (final XdmNode c : node.children()) {
          walkMap(map, c, scope, res, receiver);
        }
        receiver.endDocument();
      }
      default -> receiver.append(node.getUnderlyingNode());
    }
  }

  private NodeName toNodeName(final QName qName) {
    final StructuredQName structuredQName = qName.getStructuredQName();
    return new FingerprintedQName(
      structuredQName.getPrefix(),
      structuredQName.getNamespaceUri(),
      structuredQName.getLocalPart()
    );
  }

  /**
   * Fix the key definitions to point to the proper href.
   */
  private void fixKeyDefRefs(final KeyScope scope, final URI original, final URI renamed) {
    for (final KeyDef keyDef : scope.keyDefinition().values()) {
      if (keyDef != null && Objects.equals(keyDef.href, original) && keyDef.keys != null) {
        final String prefix = scope.name() + ".";
        for (final String key : keyDef.keys.split("\\s")) {
          if (key.startsWith(prefix)) {
            keyDef.href = renamed;
            break;
          }
        }
      }
    }
  }

  /**
   * Determine how topic is processed for key reference processing.
   *
   * @return key reference processing
   */
  private ResolveTask processTopic(final FileInfo f, final KeyScope scope, final boolean isResourceOnly) {
    final int increment = isResourceOnly && !isFormatDita(f.format()) ? 0 : 1;
    final int used = usage.getOrDefault(f.uri(), 0) + increment;
    usage.put(f.uri(), used);

    if (used > 1) {
      final URI result = addSuffix(f.result(), "-" + (used - 1));
      final URI out = tempFileNameScheme.generateTempFileName(result);
      final FileInfo fo = new FileInfo.Builder(f).uri(out).result(result).build();
      // TODO: Should this be added when content is actually generated?
      job.add(fo);
      return new ResolveTask(scope, f, fo);
    } else {
      return new ResolveTask(scope, f, null);
    }
  }

  /**
   * Process key references in a topic. Topic is stored with a new name if it's
   * been processed before.
   */
  private void processFile(final ResolveTask r, final Map<URI, String> topicIdCache) {
    final List<XMLFilter> filters = new ArrayList<>();

    final ConkeyrefFilter conkeyrefFilter = new ConkeyrefFilter();
    conkeyrefFilter.setLogger(logger);
    conkeyrefFilter.setJob(job);
    conkeyrefFilter.setKeyDefinitions(r.scope);
    conkeyrefFilter.setCurrentFile(job.tempDirURI.resolve(r.in.uri()));
    filters.add(conkeyrefFilter);

    final TopicFragmentFilter topicFragmentFilter = new TopicFragmentFilter(
      ATTRIBUTE_NAME_CONREF,
      ATTRIBUTE_NAME_CONREFEND
    );
    filters.add(topicFragmentFilter);

    final KeyrefParser parser = new KeyrefParser();
    parser.setLogger(logger);
    parser.setJob(job);
    parser.setKeyDefinition(r.scope);
    parser.setCurrentFile(job.tempDirURI.resolve(r.in.uri()));
    parser.setTopicIdCache(topicIdCache);
    parser.setReplaceKeyref(replaceKeyref);
    filters.add(parser);

    try {
      logger.debug("Using {}", r.scope.name() != null ? r.scope.name() + " scope" : "root scope");
      if (r.out != null) {
        logger.info("Processing {} to {}", job.tempDirURI.resolve(r.in.uri()), job.tempDirURI.resolve(r.out.uri()));
        job.getStore().transform(job.tempDirURI.resolve(r.in.uri()), job.tempDirURI.resolve(r.out.uri()), filters);
      } else {
        logger.info("Processing {}", job.tempDirURI.resolve(r.in.uri()));
        job.getStore().transform(job.tempDirURI.resolve(r.in.uri()), filters);
      }
      // validate resource-only list
      normalProcessingRole.addAll(parser.getNormalProcessingRoleSet());
    } catch (final DITAOTException e) {
      logger.error("Failed to process key references: {}", e.getMessage(), e);
    }
  }

  private XdmNode readMap(final FileInfo input) throws DITAOTException {
    try {
      final URI in = job.tempDirURI.resolve(input.uri());
      return job.getStore().getImmutableNode(in);
    } catch (final Exception e) {
      throw new DITAOTException("Failed to parse map: " + e.getMessage(), e);
    }
  }

  private void writeMap(final FileInfo in, final XdmNode doc) throws DITAOTException {
    try {
      final URI file = job.tempDirURI.resolve(in.uri());
      //            doc.setDocumentURI(file.toString());
      job.getStore().writeDocument(doc, file);
    } catch (final IOException e) {
      throw new DITAOTException("Failed to write map: " + e.getMessage(), e);
    }
  }
  //  /**
  //   * Serialize key scope.
  //   */
  //  XdmNode writeKeyScope(KeyScope keyScope) {
  //    var dest = new XdmDestination();
  //    try {
  //      var push = xmlUtils.getProcessor().newPush(dest);
  //      var doc = push.document(true);
  //      writeKeyScope(keyScope, doc);
  //      doc.close();
  //      return dest.getXdmNode();
  //    } catch (SaxonApiException e) {
  //      throw new RuntimeException(e);
  //    }
  //  }
  //
  //  private void writeKeyScope(KeyScope keyScope, Container parent) throws SaxonApiException {
  //    var elem = parent.element("keyScope");
  //    elem.attribute("id", keyScope.id());
  //    elem.attribute("name", keyScope.name());
  //    for (var keyDef : keyScope.keyDefinition().values()) {
  //      writeKeyDef(keyDef, elem);
  //    }
  //    for (KeyScope childScope : keyScope.childScopes()) {
  //      writeKeyScope(childScope, elem);
  //    }
  //    elem.close();
  //  }
  //
  //  private void writeKeyDef(KeyDef keyDef, Container parent) throws SaxonApiException {
  //    var elem = parent.element("keyDef");
  //    elem.attribute("format", keyDef.format);
  //    elem.attribute("keys", keyDef.keys);
  //    elem.attribute("scope", keyDef.scope);
  //    if (keyDef.href != null) {
  //      elem.attribute("href", keyDef.href.toString());
  //    }
  //    elem.attribute("version", Integer.toString(keyDef.version));
  //    copy(keyDef.element, elem);
  //    elem.close();
  //  }
  //
  //  private static void copy(XdmNode node, Container out) throws SaxonApiException {
  //    switch (node.getNodeKind()) {
  //      case DOCUMENT -> {
  //        for (var child : node.children()) {
  //          copy(child, out);
  //        }
  //      }
  //      case ELEMENT -> {
  //        var elem = out.element(node.getNodeName());
  //        for (var ns : node.select(Steps.namespace()).toList()) {
  //          var prefix = ns.getNodeName() == null ? XMLConstants.DEFAULT_NS_PREFIX : ns.getNodeName().getLocalName();
  //          if (!prefix.equals(XMLConstants.XML_NS_PREFIX)) {
  //            elem.namespace(prefix, ns.getStringValue());
  //          }
  //        }
  //        for (var attr : node.select(Steps.attribute()).toList()) {
  //          elem.attribute(attr.getNodeName(), attr.getStringValue());
  //        }
  //        for (var child : node.children()) {
  //          copy(child, elem);
  //        }
  //        elem.close();
  //      }
  //      case TEXT -> out.text(node.getStringValue());
  //      case COMMENT -> {}
  //      case PROCESSING_INSTRUCTION -> out.processingInstruction(
  //        node.getNodeName().getLocalName(),
  //        node.getStringValue()
  //      );
  //      default -> throw new IllegalArgumentException(node.getNodeKind().toString());
  //    }
  //  }
  //
  //  /**
  //   * Deserialize key scope.
  //   */
  //  KeyScope readKeyScope(XdmNode keyScope) {
  //    var id = keyScope.attribute("id");
  //    var name = keyScope.attribute("name");
  //    var keyDefinition = keyScope
  //      .select(child("keyDef"))
  //      .map(this::readKeyDef)
  //      .collect(Collectors.toMap(keyDef -> keyDef.keys, keyDef -> keyDef));
  //    var childScopes = keyScope.select(child("keyScope")).map(this::readKeyScope).toList();
  //    return new KeyScope(id, name, keyDefinition, childScopes);
  //  }
  //
  //  KeyDef readKeyDef(XdmNode keyDef) {
  //    var keys = keyDef.attribute("keys");
  //    var href = keyDef.attribute("href");
  //    var scope = keyDef.attribute("scope");
  //    var format = keyDef.attribute("format");
  //    var source = keyDef.attribute("source");
  //    var element = keyDef.select(child()).firstItem();
  //    var version = Integer.parseInt(keyDef.attribute("version"));
  //    return new KeyDef(
  //      keys,
  //      href != null ? URI.create(href) : null,
  //      scope,
  //      format,
  //      source != null ? URI.create(source) : null,
  //      element,
  //      version
  //    );
  //  }
}
