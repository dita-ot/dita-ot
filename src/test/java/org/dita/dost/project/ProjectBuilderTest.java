/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2019 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.project;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

@ParameterizedClass
@EnumSource(ProjectBuilderTest.Format.class)
public record ProjectBuilderTest(Format format) {
  public enum Format {
    JSON("json", new ObjectMapper()),
    YAML("yaml", new YAMLMapper());

    final String extension;
    final ObjectReader reader;

    Format(String extension, ObjectMapper mapper) {
      this.extension = extension;
      this.reader = mapper.readerFor(ProjectBuilder.class).with(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "simple", "common", "product", "root", "minimal", "multiple" })
  public void deserialize_success(final String name) throws IOException {
    try (
      InputStream in = getClass()
        .getClassLoader()
        .getResourceAsStream("org/dita/dost/project/" + name + "." + format().extension)
    ) {
      format().reader.readValue(in);
    }
  }

  @ParameterizedTest
  @ValueSource(
    strings = {
      "invalid_input_href", "invalid_missing_output", "invalid_missing_transtype", "invalid_missing_param_value",
    }
  )
  public void deserialize_failure(final String name) throws IOException {
    try (
      InputStream in = getClass()
        .getClassLoader()
        .getResourceAsStream("org/dita/dost/project/" + name + "." + format().extension)
    ) {
      assertThrows(JsonMappingException.class, () -> format().reader.readValue(in));
    }
  }
}
