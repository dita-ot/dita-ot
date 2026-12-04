<?xml version="1.0" encoding="UTF-8" ?>
<!--
This file is part of the DITA Open Toolkit project.

Copyright 2025 Jason Coleman

See the accompanying LICENSE file for applicable license.
-->
<xsl:stylesheet version="3.0"
                xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                xmlns:dita-ot="http://dita-ot.sourceforge.net/ns/201007/dita-ot"
                xmlns:m="http://www.w3.org/1998/Math/MathML"
                exclude-result-prefixes="dita-ot m">

  <xsl:template match="*[contains(@class, ' mathml-d/mathml ')]" name="topic.mathml-d.mathml">
    <xsl:call-template name="setaname"/>
    <xsl:apply-templates/>
  </xsl:template>

  <xsl:mode name="dita-ot:mathml-prefix" on-no-match="shallow-copy"/>

  <xsl:template match="m:math">
    <xsl:apply-templates select="." mode="dita-ot:mathml-prefix"/>
  </xsl:template>

  <xsl:template match="*[contains(@class, ' equation-d/equation-block ')]//m:math[empty(@displaystyle)]" mode="dita-ot:mathml-prefix" priority="10">
    <xsl:element name="{local-name()}" namespace="http://www.w3.org/1998/Math/MathML">
      <xsl:attribute name="displaystyle" select="'true'"/>
      <xsl:apply-templates select="@* | node()" mode="#current"/>
    </xsl:element>
  </xsl:template>

  <xsl:template match="m:*" mode="dita-ot:mathml-prefix">
    <xsl:element name="{local-name()}" namespace="http://www.w3.org/1998/Math/MathML">
      <xsl:apply-templates select="@* | node()" mode="#current"/>
    </xsl:element>
  </xsl:template>

  <!-- In DITA it is assumed that the equation-inline or equation-block will
       dictate display so ignore this attribute. So ignore @display and assume that
       MathML within an equation-block should be displayed as 'normal' (i.e., not
       'compact'. -->
  <xsl:template match="@display" mode="dita-ot:mathml-prefix"/>

</xsl:stylesheet>
