/*
 * This file is part of the DITA Open Toolkit project.
 *
 * Copyright 2019 Jarno Elovirta
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost;

import static org.dita.dost.AbstractIntegrationTest.Transtype.PREPROCESS;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

public class ITPreprocess1 extends AbstractIntegrationTest implements ITPreprocessBase {

  public ITPreprocess1 builder() {
    return new ITPreprocess1();
  }

  @Override
  Transtype getTranstype(Transtype transtype) {
    return transtype;
  }

  @Test
  public void testRngGrammarPoolNoValidate() throws Throwable {
    builder()
      .name("bookmap-rng-based-no-validate")
      .transtype(PREPROCESS)
      .input(Paths.get("main.ditamap"))
      .put("validate", "false")
      .warnCount(1)
      .errorCount(0)
      .test();
  }

  @Test
  public void testXSDValidate() throws Throwable {
    builder()
      .name("bookmap-xsd-based-validate")
      .transtype(PREPROCESS)
      .input(Paths.get("main.ditamap"))
      .put("validate", "true")
      .warnCount(0)
      .errorCount(0)
      .test();
  }

  // Regression test for #3808: <schemeref> should resolve when files are above the input directory
  @Test
  public void subjectSchemaSchemerefUplevel() throws Throwable {
    builder()
      .name("subjectschema_schemeref_uplevel")
      .transtype(PREPROCESS)
      .input(Paths.get("main/scheme.ditamap"))
      .test();
  }

  @Test
  public void subjectSchemaSchemerefFragment() throws Throwable {
    builder().name("subjectschema_schemeref_fragment").transtype(PREPROCESS).input(Paths.get("scheme.ditamap")).test();
  }

  @Test
  public void subjectSchemaSchemerefMissing() {
    final AbstractIntegrationTest test = builder()
      .name("subjectschema_schemeref_missing")
      .transtype(PREPROCESS)
      .input(Paths.get("scheme.ditamap"));

    final Throwable act = assertThrows(Throwable.class, test::test);
    assertTrue(act.getMessage().contains("[DOTX008E]"), act.getMessage());
    assertTrue(act.getMessage().contains("missing.ditamap"), act.getMessage());
  }
}
