/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2019 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.project;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.util.List;

/**
 * Project file AST builder.
 */
public class ProjectBuilder {

  @JsonProperty("deliverables")
  public List<Deliverable> deliverables;

  @JsonProperty("includes")
  public List<URI> includes;

  @JsonProperty("publications")
  public List<Publication> publications;

  @JsonProperty("contexts")
  public List<Context> contexts;

  @JsonCreator
  public ProjectBuilder(
    @JsonProperty("deliverables") List<Deliverable> deliverables,
    @JsonProperty("includes") List<URI> includes,
    @JsonProperty("publications") List<Publication> publications,
    @JsonProperty("contexts") List<Context> contexts
  ) {
    this.deliverables = deliverables;
    this.includes = includes;
    this.publications = publications;
    this.contexts = contexts;
  }

  public record Deliverable(
    @JsonProperty("name") String name,
    @JsonProperty("id") String id,
    @JsonProperty("context") Context context,
    @JsonProperty(value = "output", required = true) URI output,
    @JsonProperty("publication") Publication publication
  ) {
    public record Profile(@JsonProperty("ditavals") List<URI> ditavals) {}
  }

  public record Context(
    @JsonProperty("name") String name,
    @JsonProperty("id") String id,
    @JsonProperty("idref") String idref,
    @JsonProperty("input") List<URI> input,
    @JsonProperty("profiles") Deliverable.Profile profiles
  ) {
    public Context {
      if (idref == null && input == null) {
        throw new IllegalArgumentException("missing required key \"input\"");
      }
      if (input != null) {
        input.forEach(ProjectBuilder::validateURI);
      }
    }
  }

  public record Publication(
    @JsonProperty("name") String name,
    @JsonProperty("id") String id,
    @JsonProperty("idref") String idref,
    @JsonProperty("transtype") String transtype,
    @JsonProperty("params") List<Param> params,
    @JsonProperty("profiles") Deliverable.Profile profiles
  ) {
    public Publication {
      if (idref == null && transtype == null) {
        throw new IllegalArgumentException("missing required key \"transtype\"");
      }
    }
    public record Param(
      @JsonProperty(value = "name", required = true) String name,
      @JsonProperty("value") String value,
      @JsonProperty("href") URI href,
      @JsonProperty("path") URI path
    ) {
      public Param {
        if (value == null && href == null && path == null) {
          throw new IllegalArgumentException("missing required key \"href\", \"path\", or \"value\"");
        }
        validateURI(href);
      }
    }
  }

  private static void validateURI(URI href) {
    if (href != null && href.toString().isEmpty()) {
      throw new IllegalArgumentException(
        "value of key \"href\" is invalid; must be a URI with length at least 1 (actual length was 0)"
      );
    }
  }
}
