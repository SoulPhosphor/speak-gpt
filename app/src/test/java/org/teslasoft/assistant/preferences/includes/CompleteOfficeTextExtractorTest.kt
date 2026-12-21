/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 **************************************************************************/

package org.teslasoft.assistant.preferences.includes

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CompleteOfficeTextExtractorTest {

    @Test
    fun xlsxIncludesVisibleAndHiddenWorksheets() {
        val file = workbook(
            relationships = mapOf(
                "rId1" to "worksheets/sheet1.xml",
                "rId2" to "worksheets/sheet2.xml"
            )
        )
        try {
            val result = CompleteOfficeTextExtractor.extractXlsx(
                file,
                ImportMemoryBudget.forTest(32L * 1024L * 1024L),
                OfficeArchiveExpansionGuard(file.length(), 256L * 1024L * 1024L)
            )
            assertTrue(result is CompleteOfficeTextExtractor.Result.Success)
            val text = (result as CompleteOfficeTextExtractor.Result.Success).text
            assertTrue(text.contains("[Sheet: Visible]"))
            assertTrue(text.contains("alpha"))
            assertTrue(text.contains("[Sheet: Hidden]"))
            assertTrue(text.contains("omega"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingWorksheetRelationshipFailsInsteadOfSubstitutingAnotherSheet() {
        val file = workbook(
            relationships = mapOf("rId1" to "worksheets/sheet1.xml")
        )
        try {
            val result = CompleteOfficeTextExtractor.extractXlsx(
                file,
                ImportMemoryBudget.forTest(32L * 1024L * 1024L),
                OfficeArchiveExpansionGuard(file.length(), 256L * 1024L * 1024L)
            )
            assertTrue(result is CompleteOfficeTextExtractor.Result.Corrupted)
        } finally {
            file.delete()
        }
    }

    @Test fun editableWordPreservesStyleOverridesWithoutChangingOrdinaryChat() {
        val file = File.createTempFile("editable-", ".docx")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.add("word/styles.xml", """<styles xmlns="urn:test">
                    <style styleId="Base"><pPr><jc val="center"/></pPr><rPr><b/></rPr></style>
                    <style styleId="Child"><basedOn val="Base"/></style></styles>""")
                zip.add("word/document.xml", """<document xmlns="urn:test"><body>
                    <p><pPr><pStyle val="Child"/></pPr><r><t>Title</t></r></p>
                    <p><pPr><pStyle val="Child"/><jc val="left"/></pPr>
                    <r><rPr><b val="0"/></rPr><t>Plain</t></r></p></body></document>""")
            }
            fun budget() = ImportMemoryBudget.forTest(32000000L)
            fun guard() = OfficeArchiveExpansionGuard(file.length(), 256000000L)
            val result = CompleteOfficeTextExtractor.editableDocx(file, budget(), guard())
            org.junit.Assert.assertEquals("**Title** {.center}\n\nPlain {.left}", result.first)
            val ordinary = CompleteOfficeTextExtractor.extractDocx(file, budget(), guard())
            org.junit.Assert.assertEquals("Title\nPlain", (ordinary as CompleteOfficeTextExtractor.Result.Success).text)
        } finally { file.delete() }
    }

    @Test fun editableWordTableRetainsColumnAlignmentAndHorizontalSpan() {
        val file = File.createTempFile("editable-table-", ".docx")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.add("word/document.xml", """<document xmlns="urn:test"><body><tbl>
                    <tr><tc><p><pPr><jc val="center"/></pPr><r><t>A</t></r></p></tc>
                    <tc><p><pPr><jc val="right"/></pPr><r><t>B</t></r></p></tc></tr>
                    <tr><tc><tcPr><gridSpan val="2"/></tcPr><p><r><t>Both</t></r></p></tc></tr>
                    </tbl></body></document>""")
            }
            val result = CompleteOfficeTextExtractor.editableDocx(file, ImportMemoryBudget.forTest(32000000L),
                OfficeArchiveExpansionGuard(file.length(), 256000000L))
            org.junit.Assert.assertEquals("| A | B |\n| :---: | ---: |\n| Both ||", result.first.trimEnd())
        } finally { file.delete() }
    }

    @Test fun adjacentWordRunsShareDelimitersUntilStyleOrParagraphChanges() {
        val file = File.createTempFile("split-word-", ".docx")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.add("word/document.xml", """<document xmlns="urn:test"><body>
                    <p><r><rPr><b/></rPr><t>Hel</t></r><r><rPr><b/></rPr><t>lo </t></r>
                    <r><rPr><b/></rPr><t>there </t></r><r><t>again</t></r></p>
                    <p><r><rPr><b/></rPr><t>Next</t></r></p></body></document>""")
            }
            val result = CompleteOfficeTextExtractor.editableDocx(file, ImportMemoryBudget.forTest(32000000L),
                OfficeArchiveExpansionGuard(file.length(), 256000000L))
            org.junit.Assert.assertEquals("**Hello there** again\n\n**Next**", result.first)
        } finally { file.delete() }
    }

    @Test fun wordBreaksInsideCellsKeepOneRowAndReportReducedFormatting() {
        val file = File.createTempFile("cell-break-", ".docx")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.add("word/document.xml", """<document xmlns="urn:test"><body><tbl><tr>
                    <tc><p><r><t>A</t><br/><t>B</t><cr/><t>C</t></r></p></tc>
                    <tc><p><r><t>D</t></r></p></tc></tr></tbl></body></document>""")
            }
            val result = CompleteOfficeTextExtractor.editableDocx(file, ImportMemoryBudget.forTest(32000000L),
                OfficeArchiveExpansionGuard(file.length(), 256000000L))
            org.junit.Assert.assertEquals("| A B C | D |\n| --- | --- |", result.first.trimEnd())
            org.junit.Assert.assertTrue(result.second)
        } finally { file.delete() }
    }

    private fun workbook(relationships: Map<String, String>): File {
        val file = File.createTempFile("complete-workbook-", ".xlsx")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.add(
                "xl/workbook.xml",
                """
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="Visible" sheetId="1" r:id="rId1"/>
                        <sheet name="Hidden" sheetId="2" state="hidden" r:id="rId2"/>
                      </sheets>
                    </workbook>
                """.trimIndent()
            )
            zip.add(
                "xl/_rels/workbook.xml.rels",
                buildString {
                    append(
                        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">"""
                    )
                    for ((id, target) in relationships) {
                        append("""<Relationship Id="$id" Target="$target"/>""")
                    }
                    append("</Relationships>")
                }
            )
            zip.add("xl/worksheets/sheet1.xml", worksheet("alpha"))
            zip.add("xl/worksheets/sheet2.xml", worksheet("omega"))
        }
        return file
    }

    private fun worksheet(value: String): String =
        """
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1"><c r="A1" t="inlineStr"><is><t>$value</t></is></c></row>
              </sheetData>
            </worksheet>
        """.trimIndent()

    private fun ZipOutputStream.add(name: String, value: String) {
        putNextEntry(ZipEntry(name))
        write(value.toByteArray(Charsets.UTF_8))
        closeEntry()
    }
}
