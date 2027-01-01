<?xml version="1.0" encoding="UTF-8"?>
<!--
This file is part of the DITA Open Toolkit project.

Copyright 2025 Jason Coleman

See the accompanying LICENSE file for applicable license.
-->
<xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:fo="http://www.w3.org/1999/XSL/Format"
  xmlns:ditaarch="http://dita.oasis-open.org/architecture/2005/"
  xmlns:dita-ot="http://dita-ot.sourceforge.net/ns/201007/dita-ot"
  exclude-result-prefixes="xs ditaarch"
  version="3.0">

  <xsl:template match="*[contains(@class,' equation-d/equation-block ')]" name="topic.equation-d.equation-block">
    <fo:block xsl:use-attribute-sets="eqn-block">
      <xsl:call-template name="commonattributes"/>
      <xsl:apply-templates select="* except *[contains(@class, ' equation-d/equation-number ')] | text()"/>
      <xsl:apply-templates select="*[contains(@class, ' equation-d/equation-number ')]"/>
    </fo:block>
  </xsl:template>

  <xsl:template match="*[contains(@class,' equation-d/equation-figure ')]" name="topic.equation-d.equation-figure">
    <fo:block xsl:use-attribute-sets="eqn-fig">
      <xsl:call-template name="commonattributes"/>
      <xsl:apply-templates/>
    </fo:block>
  </xsl:template>

  <xsl:template match="*[contains(@class,' equation-d/equation-inline ')]" name="topic.equation-d.equation-inline">
    <fo:inline xsl:use-attribute-sets="font.math">
      <xsl:call-template name="commonattributes"/>
      <xsl:apply-templates/>
    </fo:inline>
  </xsl:template>

  <xsl:template match="*[contains(@class,' equation-d/equation-number ')]" name="topic.equation-d.equation-number">
    <fo:leader leader-pattern="space" />
    <fo:inline xsl:use-attribute-sets="eqn-num">
      <xsl:text>(</xsl:text>
      <xsl:apply-templates select="." mode="eqn.title-number"/>
      <xsl:text>)</xsl:text>
    </fo:inline>
  </xsl:template>

  <xsl:template match="*[contains(@class,' equation-d/equation-number ')]" mode="eqn.title-number">
    <xsl:choose>
      <xsl:when test="* or text()">
        <xsl:apply-templates/>
      </xsl:when>
      <xsl:otherwise>
        <xsl:value-of select="count(key('enumerableByClass', 'equation-d/equation-number')[. &lt;&lt; current()][dita-ot:notExcludedByDraftElement(.)]) + 1"/>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:template>

  <!-- Preprocessing numbers equations per topic, but PDF numbers them per document -->
  <xsl:template match="*[contains(@class, ' equation-d/equation-block ')][*[contains(@class, ' equation-d/equation-number ')]]"
    mode="retrieveReferenceTitle">
    <xsl:call-template name="getVariable">
      <xsl:with-param name="id" select="'Equation'"/>
    </xsl:call-template>
    <xsl:text> </xsl:text>
    <xsl:apply-templates select="*[contains(@class, ' equation-d/equation-number ')][1]" mode="eqn.title-number"/>
  </xsl:template>

  <!-- attr sets -> Move to attr file -->

  <xsl:attribute-set name="math-indent">

  </xsl:attribute-set>

  <xsl:attribute-set name="eqn-fig">
  </xsl:attribute-set>

  <xsl:attribute-set name="eqn-block" use-attribute-sets="font.math">
    <xsl:attribute name="margin-left" select="if (not(ancestor::*[contains(@class,' topic/dd ')] or ancestor::*[contains(@class,' topic/entry ')]))
                                              then '10mm'
                                              else '0'"/>
    <xsl:attribute name="text-align-last" select="if (*[contains(@class, ' equation-d/equation-number ')])
                                                  then 'justify'
                                                  else 'inherit'"/>
  </xsl:attribute-set>

  <xsl:attribute-set name="eqn-num">
    <xsl:attribute name="font-style">normal</xsl:attribute>
    <xsl:attribute name="font-weight">normal</xsl:attribute>
  </xsl:attribute-set>

  <xsl:attribute-set name="font.math">
    <xsl:attribute name="font-family">Serif</xsl:attribute>
    <xsl:attribute name="font-weight">400</xsl:attribute>
    <xsl:attribute name="font-style">italic</xsl:attribute>
  </xsl:attribute-set>

</xsl:stylesheet>
