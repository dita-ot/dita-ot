/*
 * This file is part of the DITA Open Toolkit project.
 *
 * See the accompanying LICENSE file for applicable license.
 */

package org.dita.dost.store;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.StringReader;
import java.net.URI;
import java.util.List;
import java.util.stream.IntStream;
import javax.xml.transform.stream.StreamSource;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XdmNode;
import org.dita.dost.util.XMLUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class CacheStoreTest {

  private final XMLUtils xmlUtils = new XMLUtils();

  @TempDir
  private File tempDir;

  @Test
  public void testWriteDocumentFromMultipleThreads() throws Exception {
    final CacheStore store = new CacheStore(tempDir, xmlUtils);
    final List<URI> uris = IntStream
      .range(0, 5000)
      .mapToObj(i -> tempDir.toURI().resolve("topic-" + i + ".dita"))
      .toList();

    uris
      .parallelStream()
      .forEach(uri -> {
        try {
          store.writeDocument(newNode(uri), uri);
        } catch (Exception e) {
          throw new RuntimeException(e);
        }
      });

    for (final URI uri : uris) {
      assertNotNull(store.getImmutableNode(uri), uri.toString());
    }
  }

  private XdmNode newNode(final URI uri) throws SaxonApiException {
    return xmlUtils
      .getProcessor()
      .newDocumentBuilder()
      .build(new StreamSource(new StringReader("<topic/>"), uri.toString()));
  }
}
