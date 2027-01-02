# DITA Open Toolkit Agent Guide

DITA Open Toolkit (DITA-OT) is a publishing engine for DITA content, built on Java 17+, Ant, and XSLT. It runs a pipeline of preprocessing modules, followed by processing specific to each output format, such as HTML5 or PDF.

## Commands

```shell
./gradlew          # default task `buildLocal`: build the JARs and run the integrator to make `src/main` a runnable toolkit
./gradlew check    # `spotlessCheck`, `test`, `integrationTest`, and `e2eTest`
./gradlew dist     # distribution ZIP in `build/distributions`, including bundled plug-ins and documentation
./gradlew dist -PskipGenerateDocs=true   # the same, without building the documentation from `src/main/docsrc`
```

## General Design

- The core toolkit code lives under `src/main/java/org/dita/dost`. Package names generally reflect pipeline roles such as readers, writers, modules, platform integration, logging, and utilities:
  - `module/` holds the pipeline modules, created through `ModuleFactory` and driven by `pipeline/`.
  - `reader/` and `writer/` hold SAX-based readers and filters.
  - `platform/` implements plug-in integration.
  - `ant/` and `invoker/` expose the modules to Ant and the command line.
  - `store/` abstracts temporary file storage.
- The runnable toolkit layout is assembled under `src/main`. Treat `src/main/bin`, `src/main/config`, and `src/main/resources` as runtime assets that support the distribution, not as disconnected samples.
- XSLT code common to all transformation types lives under `src/main/plugins/org.dita.base`. Processing that updates the preprocessing steps or that is common to all transform types goes in this plugin.
- Built-in transforms live under `src/main/plugins`. The `org.dita.html5`, `org.dita.htmlhelp`, `org.dita.pdf2`, and `org.dita.pdf2.fop` directories are also Gradle subprojects. Keep format-specific changes in the owning plugin when possible; move logic into shared `org.dita.dost` (for Java code) or `src/main/plugins/org.dita.base` (for XSLT or Ant code) only when multiple transforms need it.
- Each plug-in has a `plugin.xml`. The integrator (`src/main/integrator.xml` and `org.dita.dost.platform`) merges plug-in extension points into generated files.
- Files named `*_template.*` are the sources for generated files, for example `build_preprocess_template.xml` for `build_preprocess.xml`. Edit the template, not the generated file.
- Other plug-ins, such as index, normalize, the DITA 1.2 and 2.0 grammars, LwDITA, and the PDF theme plug-in, are not built from this repository. The `dist` task installs them from external releases listed in `bundledPlugins` in `build.gradle`.
- `src/main/docsrc` is a Git submodule for the documentation source. Treat work there as documentation-repo work, not as ordinary changes to the core toolkit repository.
- `src/main/lib` and generated plugin assets are populated by the build. Prefer changing source files or build logic over hand-editing generated output.

## Working Style

- Follow the coding and test style already used in the surrounding files. Match naming, imports, assertion style, helper usage, and the level of abstraction already present nearby.
- Keep changes confined to the feature or fix being worked on. Do not mix unrelated cleanup, refactors, or formatting churn into the same change.
- Prefer existing extension points, pipeline stages, builders, and helpers over introducing new abstractions for one-off cases.
- For Java formatting, use `./gradlew spotlessApply`. Verify formatting with `./gradlew spotlessCheck`.

## Tests

- Unit tests are named `*Test` and run with `./gradlew test`, which also runs the XSpec tests. Put them under `src/test/java` in the matching package for the code under test.
- Integration tests are named `IT*` and run with `./gradlew integrationTest`. Reuse `AbstractIntegrationTest` and the fixture layout in `src/test/resources` when the change affects toolkit processing behavior rather than an isolated class.
- Integration tests run against the toolkit in `src/main` (`integrationTest` runs `buildLocal` first). `AbstractIntegrationTest` has a fluent API, such as `.transtype()`, `.input()`, `.put()`, and `.warnCount()`. Pass `-Dlog_level=...` or `-Dtest=...` to set the corresponding system properties for the tests.
- End-to-end tests are named `EndToEndTest*` and run with `./gradlew e2eTest`.
- XSLT behavior is covered by XSpec files under `src/test/xsl/**/*.xspec`. Add or update XSpec coverage when changing XSL templates or XPath/XSLT helper functions.
- Keep bug reproductions as small as possible. Prefer the smallest focused fixture, map, topic, or command invocation that demonstrates the problem.
- To run a single test class, use `--tests`, for example `./gradlew test --tests 'org.dita.dost.util.FileUtilsTest'` (append `.method` for one test) or `./gradlew integrationTest --tests 'org.dita.dost.ITFormatHtml5'`.
- While iterating, run the narrowest relevant test task first. Before finishing, run the full relevant Gradle task for the area you changed. Use `./gradlew check` when the change spans multiple test layers.

## Issues

- Keep issue descriptions terse.
- Start with the use case that prompted the issue.
- If reporting a bug, include a test case. Make the test case as small as possible while still reproducing the issue.
- State expected behavior and actual behavior plainly.

## Pull Requests

- Keep pull request descriptions terse.
- Start with the use case that prompted the change.
- Include the test cases that validate the new or updated behavior, including any new or updated automated tests.
- Keep changes confined to the feature or fix.
- If the pull request fixes or implements an issue, include a link to the issue as "Fixes #xxxx".

## Git

- Group related changes to single commits, so code and tests are changed in the same commit.
- Keep commit messages terse and follow common conventions for first commit line length.
- Identify code generated by an AI or LLM agent in the commit author or a co-author trailer. Name the specific model that prepared the commit, such as `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`, not just the product (`Claude`, `Codex`, `Cursor`). Use the model actually used for that commit, which may differ between commits.
- Every commit must have a [Developer Certificate of Origin](https://developercertificate.org/) (DCO) sign-off by a human who confirms that the contribution follows it. An AI or LLM agent cannot sign off a commit.
  - An agent may add the human's `Signed-off-by` trailer (`git commit -s`, using the configured Git user) only when that person has explicitly reviewed the changes in the current agent session and then instructed the agent to commit. The sign-off is the person's certification, not the agent's; an agent never signs off under its own name.
  - Without that review and instruction (for example, if the person only asked for the work to be done), commit without a sign-off or don't commit, and tell them that the sign-off is still needed.
- Put the agent's `Co-Authored-By` trailer _before_ the human's `Signed-off-by` trailer, to reflect the order of work: the agent prepares the change, then the human gives the final approval. Include `Co-Authored-By` in the commit message, so that `git commit -s` adds the sign-off after it. Check the order again after amending or rewording a commit.

  ```text
  Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>
  Signed-off-by: Jane Doe <jane.doe@example.com>
  ```
