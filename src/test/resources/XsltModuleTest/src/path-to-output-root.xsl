<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:dita-ot="http://dita-ot.sourceforge.net/ns/201007/dita-ot"
  exclude-result-prefixes="dita-ot"
  version="3.0">

  <xsl:param name="dita-ot:path-to-output-root" select="'unset'"/>

  <xsl:template match="/">
    <res path="{$dita-ot:path-to-output-root}"/>
  </xsl:template>

</xsl:stylesheet>
