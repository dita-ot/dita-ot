<?xml version="1.0" encoding="UTF-8"?>
<!--
This file is part of the DITA Open Toolkit project.

Copyright 2026 Jason Coleman

See the accompanying LICENSE file for applicable license.
-->
<xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:dita-ot="http://dita-ot.sourceforge.net/ns/201007/dita-ot"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:fo="http://www.w3.org/1999/XSL/Format"
  xmlns:opentopic-func="http://www.idiominc.com/opentopic/exsl/function"
  xmlns:m="http://www.w3.org/1998/Math/MathML"
  exclude-result-prefixes="#all"
  version="3.0">

  <xsl:template match="*[contains(@class, ' mathml-d/mathml ')]">
    <fo:inline>
      <fo:instream-foreign-object alignment-baseline="mathematical">
        <xsl:if test="ancestor::*[contains(@class, ' equation-d/equation-figure ')]/@scale">
          <xsl:attribute name="content-width" select="ancestor::*[contains(@class, ' equation-d/equation-figure ')]/@scale || '%'"/>
        </xsl:if>
        <xsl:copy-of select="node()"/>
      </fo:instream-foreign-object>
    </fo:inline>
  </xsl:template>

</xsl:stylesheet>
