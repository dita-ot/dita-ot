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

  <xsl:template match="m:math">
    <xsl:apply-templates select="." mode="dita-ot:mathml-prefix"/>
  </xsl:template>

  <xsl:template match="m:*" mode="dita-ot:mathml-prefix" priority="10">
    <xsl:element name="{local-name()}" namespace="http://www.w3.org/1998/Math/MathML">
      <xsl:apply-templates select="." mode="mathml-displaystyle"/>
      <xsl:apply-templates select="@* | node()" mode="#current"/>
    </xsl:element>
  </xsl:template>

  <xsl:template match="@* | node()" mode="dita-ot:mathml-prefix">
    <xsl:copy>
      <xsl:apply-templates select="@* | node()" mode="#current"/>
    </xsl:copy>
  </xsl:template>

  <!-- TODO: this may need to be moved to 'topicpull' so that common mathml processing can also be done here -->
  <xsl:template match="*[contains(@class, ' mathml-d/mathmlref ')]" name="topic.mathml-d.mathmlref">
    <xsl:apply-templates select="*[contains(@class, ' ditaot-d/ditaval-startprop ')]" mode="out-of-line"/>
    <xsl:variable name="target" as="element()?">
      <xsl:choose>
        <xsl:when test="contains(@href, '#')">
          <xsl:variable name="filepath" select="substring-before(@href, '#')"/>
          <xsl:variable name="id" select="substring-after(@href, '#')"/>
          <xsl:sequence select="document($filepath,.)//*[@id = $id]"/>
        </xsl:when>
        <xsl:otherwise>
          <xsl:sequence select="document(@href)/*"/>
        </xsl:otherwise>
      </xsl:choose>
    </xsl:variable>
    <xsl:choose>
      <xsl:when test="exists($target)">
        <xsl:copy-of select="$target"/>
      </xsl:when>
      <xsl:otherwise>
        <span>
          <xsl:call-template name="commonattributes"/>
          <xsl:call-template name="setid"/>
          <xsl:copy-of select="$target"/>
        </span>
      </xsl:otherwise>
    </xsl:choose>

    <xsl:apply-templates select="*[contains(@class, ' ditaot-d/ditaval-endprop ')]" mode="out-of-line"/>
  </xsl:template>

  <!-- In DITA it is assumed that the equation-inline or equation-block will
       dictate display so ignore this attribute. So ignore @display and assume that
       MathML within an equation-block should be displayed as 'normal' (i.e., not
       'compact'. -->
  <xsl:template match="@display" mode="dita-ot:mathml-prefix"/>

  <xsl:mode name="mathml-displaystyle" on-no-match="deep-skip"/>

  <xsl:template match="equation-block//math[not(@displaystyle)]" mode="mathml-displaystyle">
    <xsl:attribute name="displaystyle" select="'true'"/>
  </xsl:template>

</xsl:stylesheet>
