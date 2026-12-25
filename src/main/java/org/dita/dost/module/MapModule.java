/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2026 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.module;

import static net.sf.saxon.s9api.streams.Predicates.empty;
import static net.sf.saxon.s9api.streams.Steps.attribute;
import static org.dita.dost.util.Configuration.configuration;
import static org.dita.dost.util.Constants.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.sf.saxon.s9api.XdmNode;
import net.sf.saxon.s9api.streams.Predicates;
import net.sf.saxon.s9api.streams.Step;
import net.sf.saxon.s9api.streams.Steps;
import org.dita.dost.exception.DITAOTException;
import org.dita.dost.module.filter.MapBranchFilterModule;
import org.dita.dost.pipeline.AbstractPipelineInput;
import org.dita.dost.pipeline.AbstractPipelineOutput;
import org.dita.dost.util.DitaUtils;
import org.dita.dost.util.Job.FileInfo;

public class MapModule extends AbstractPipelineModuleImpl {

  private final Predicate<FileInfo> fileInfoFilter = fi -> {
    //    return DitaUtils.isDitaMap(fi) && (fi.isInput() || fi.isResourceOnly());
    return DitaUtils.isDitaMap(fi) && (fi.isInput() || fi.isInputResource());
  };

  private int maxIterationCount;
  private MaprefModule maprefModule;
  private List<AbstractPipelineModuleImpl> modules;

  private void init(AbstractPipelineInput input) throws DITAOTException {
    maxIterationCount =
      Optional
        .ofNullable(input.getAttribute("max-iteration-count"))
        .or(() -> Optional.ofNullable(configuration.get("preprocess.max-iteration-count")))
        .map(value -> {
          try {
            return Integer.parseInt(value.trim());
          } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid max iteration count '" + value + "', expected an integer", e);
          }
        })
        .orElse(10);
    var skipMapProfile = input.getAttribute("preprocess.map-profile.skip") != null;
    var skipBranchFilter = input.getAttribute("preprocess.branch-filter.skip") != null;
    var filterOnParse = Boolean.parseBoolean(input.getAttribute("map.filter-on-parse"));
    var skipKeyref = input.getAttribute("preprocess.keyref.skip") != null;

    modules = new ArrayList<>();

    if (!skipMapProfile && filterOnParse) {
      var profileModule = new ProfileModule();
      profileModule.setFileInfoFilter(fileInfoFilter);
      modules.add(profileModule);
    }

    if (!skipBranchFilter) {
      var mapBranchFilterModule = new MapBranchFilterModule();
      // TODO
      //    mapBranchFilterModule.setIgnoreKeySpaceRewrite(true);
      modules.add(mapBranchFilterModule);
    }

    if (!skipKeyref) {
      var keyrefModule = new KeyrefModule();
      // XXX: No need to read initial key space anymore because we're reusing the same module
      //      try {
      //        var keySpaceFile = job.tempDirURI.resolve(".key-space.xml");
      //        logger.info("Reading " + keySpaceFile);
      //        var keySpace = job.getStore().getImmutableNode(keySpaceFile);
      //        keyrefModule.readKeyScope(keySpace);
      //      } catch (IOException e) {
      //        throw new DITAOTException("Failed to read key space: " + e.getMessage(), e);
      //      }
      keyrefModule.setFileInfoFilter(fileInfoFilter);
      modules.add(keyrefModule);
    }

    maprefModule = new MaprefModule();
    maprefModule.setFileInfoFilter(fileInfoFilter);
    modules.add(maprefModule);

    for (AbstractPipelineModuleImpl module : modules) {
      module.setJob(job);
      module.setXmlUtils(xmlUtils);
      module.setLogger(logger);
      module.setParallel(parallel);
      module.setProcessingMode(processingMode);
    }
  }

  @Override
  public AbstractPipelineOutput execute(final AbstractPipelineInput input) throws DITAOTException {
    init(input);

    logger.info("Running {}", maprefModule.getClass().getSimpleName());
    maprefModule.execute(input);
    maprefModule.reset();

    for (int i = 0; i < maxIterationCount; i++) {
      logger.info("Run map module iteration {}", i + 1);
      for (AbstractPipelineModuleImpl module : modules) {
        logger.info("Running {}", module.getClass().getSimpleName());
        // TODO: keep track which files still have something to process and only process them
        module.execute(input);
      }
      if (!hasUnresolvedKeyrefs()) {
        logger.warn("No topicref with @keyref and no @href, stop iteration");
        return null;
      }
      modules.forEach(AbstractPipelineModule::reset);
    }
    if (hasUnresolvedKeyrefs()) {
      logger.warn("Done with {} iterations, break to prevent infinite loop", maxIterationCount);
    }
    return null;
  }

  private static final Step<XdmNode> hasTopicrefWithKeyref = Steps
    .descendant(MAP_TOPICREF.matcher())
    .where(empty(attribute(ATTRIBUTE_NAME_HREF)).and(Predicates.exists(attribute(ATTRIBUTE_NAME_KEYREF))));

  private boolean hasUnresolvedKeyrefs() {
    return job
      .getFileInfo(fileInfoFilter)
      .stream()
      .anyMatch(fi -> {
        try {
          var doc = job.getStore().getImmutableNode(job.tempDirURI.resolve(fi.uri()));
          return doc.select(hasTopicrefWithKeyref).exists();
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
      });
  }
}
