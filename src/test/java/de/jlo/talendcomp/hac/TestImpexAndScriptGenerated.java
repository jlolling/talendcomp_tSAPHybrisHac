package de.jlo.talendcomp.hac;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import de.jlo.talendcomp.javajet.JetComponent;
import de.jlo.talendcomp.javajet.mock.FakeConnection;
import de.jlo.talendcomp.javajet.mock.FakeMetadataColumn;
import de.jlo.talendcomp.javajet.mock.FakeMetadataTable;
import de.jlo.talendcomp.javajet.mock.FakeNode;

/**
 * Generates the job code of the components for impex import, impex export and scripts,
 * compiles it and runs it against a replacement of the Hybris Admin Console.
 */
public class TestImpexAndScriptGenerated extends GeneratedJobTestBase {

	private static final String IMPORT = "tSAPHybrisHacImpexImport_1";
	private static final String ERRORS = "tSAPHybrisHacImpexImportErrors_1";
	private static final String EXPORT = "tSAPHybrisHacImpexExport_1";
	private static final String SCRIPT = "tSAPHybrisHacExecuteScript_1";
	private static final String HEADER = "INSERT_UPDATE Product;code[unique=true];name";

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private static JetComponent load(String cid) {
		return JetComponent.load(Paths.get("src/main/components/" + cid.substring(0, cid.lastIndexOf('_'))));
	}

	private static String javaString(String text) {
		return "\"" + text.replace("\\", "\\\\") + "\"";
	}

	/**
	 * row1 --&gt; tSAPHybrisHacImpexImport_1, OnSubjobOk: tSAPHybrisHacImpexImportErrors_1 --&gt; row2
	 * @return the error records
	 */
	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> runImport(Map<String, Object> globalMap) throws Exception {
		JetComponent importer = load(IMPORT);
		JetComponent errors = load(ERRORS);
		FakeMetadataTable input = new FakeMetadataTable("input")
				.addColumn(new FakeMetadataColumn("product_id", "id_Integer").nullable(true).key(true))
				.addColumn("impex", "id_String", true);
		FakeMetadataTable output = new FakeMetadataTable("output")
				.addColumn("ERROR_LINE_CONTENT", "id_String", true)
				.addColumn("ERROR_LINE_NUMBER", "id_Integer", true)
				.addColumn("DATA_LINE_NUMBER", "id_Integer", true)
				.addColumn("product_id", "id_String", true);
		FakeNode source = new FakeNode("tFixedFlowInput_1", "tFixedFlowInput").setSchema(input);
		FakeNode importNode = importer.createNode(IMPORT).setSchema(input.copy(IMPORT));
		setConnection(importNode, false);
		importNode.setParam("IMPEX_DATA_INPUT_COLUMN", "impex");
		importNode.setParam("IMPEX_HEADER", javaString(HEADER));
		FakeConnection.connect(source, importNode, "row1");
		FakeNode errorsNode = errors.createNode(ERRORS).setSchema(output);
		errorsNode.setParam("IMPEX_IMPORT_COMPONENT", IMPORT);
		FakeConnection.connect(errorsNode, new FakeNode("tLogRow_1", "tLogRow").setSchema(output.copy("tLogRow_1")), "row2");
		return (List<Map<String, Object>>) runJob(struct("row1", input) + struct("row2", output),
				"java.util.List<java.util.Map<String, Object>> result = new java.util.ArrayList<>();\n"
				+ importer.generate(JetComponent.BEGIN, importNode) + "\n"
				+ "Object[][] data = {{1, null}, {1234567, \"4711;Screw\"}, {1234568, \"4712;Nut & bolt\"}, {2, \" \"}, {1234569, \"4711;Screw\"}};\n"
				+ "for (Object[] d : data) {\n"
				+ "row1.product_id = (Integer) d[0]; row1.impex = (String) d[1];\n"
				+ importer.generate(JetComponent.MAIN, importNode) + "\n}\n"
				+ importer.generate(JetComponent.END, importNode) + "\n"
				+ errors.generate(JetComponent.BEGIN, errorsNode) + "\n"
				+ collect("row2", output)
				+ errors.generate(JetComponent.END, errorsNode) + "\n"
				+ "return result;\n", globalMap);
	}

	@Test
	public void testImportWithoutErrors() throws Exception {
		importResult = "<html><body><div class=\"impexResult\"><pre></pre></div></body></html>";
		Map<String, Object> globalMap = new HashMap<>();
		assertTrue(runImport(globalMap).isEmpty());
		assertEquals(5, globalMap.get(IMPORT + "_NB_LINE"));
		assertEquals(2, globalMap.get(IMPORT + "_NB_LINE_IMPEX"));
		assertEquals("the same line twice", 1, globalMap.get(IMPORT + "_NB_LINE_REJECTED"));
		assertEquals(false, globalMap.get(IMPORT + "_HAS_ERRORS"));
		assertEquals(HEADER + "\n;4711;Screw\n;4712;Nut & bolt\n", requests.get("impex/import").get("scriptContent"));
	}

	@Test
	public void testImportErrorsWithCorrelationKey() throws Exception {
		importResult = "<html><body><div class=\"impexResult\"><pre>" + HEADER + "\n"
				+ ",,,,cannot create item;4712;Nut &amp; bolt\n"
				+ ",,,,unknown line\n</pre></div></body></html>";
		Map<String, Object> globalMap = new HashMap<>();
		List<Map<String, Object>> errors = runImport(globalMap);
		assertEquals(true, globalMap.get(IMPORT + "_HAS_ERRORS"));
		assertEquals("header line and 2 errors", 3, errors.size());
		Map<String, Object> error = errors.get(1);
		assertEquals("1234568", error.get("product_id"));
		assertEquals(2, error.get("DATA_LINE_NUMBER"));
		assertEquals(1, error.get("ERROR_LINE_NUMBER"));
		assertEquals(",,,,cannot create item;4712;Nut & bolt", error.get("ERROR_LINE_CONTENT"));
		assertNull("no matching line", errors.get(2).get("product_id"));
		assertEquals(-1, errors.get(2).get("DATA_LINE_NUMBER"));
		assertEquals(3, globalMap.get(ERRORS + "_NB_LINE"));
	}

	@Test
	public void testImportFails() {
		importResult = "<html><body><div class=\"error\">import not possible</div></body></html>";
		Map<String, Object> globalMap = new HashMap<>();
		assertThrows(RuntimeException.class, () -> runImport(globalMap));
		String message = (String) globalMap.get(IMPORT + "_ERROR_MESSAGE");
		assertTrue("ERROR_MESSAGE: " + message, message != null && message.contains("Impex import failed"));
	}

	private void runExport(File zip, Map<String, Object> globalMap) throws Exception {
		JetComponent component = load(EXPORT);
		FakeNode node = component.createNode(EXPORT);
		setConnection(node, false);
		node.setParam("IMPEX_HEADER", javaString(HEADER));
		node.setParam("OUTPUT_ZIP_FILE", javaString(zip.getAbsolutePath()));
		runJob("", component.generate(JetComponent.BEGIN, node) + "\n" + component.generate(JetComponent.MAIN, node) + "\nreturn null;\n", globalMap);
	}

	@Test
	public void testExport() throws Exception {
		exportResult = "<html><body><div id=\"downloadExportResultData\"><a href=\"download/export.zip\">export.zip</a></div></body></html>";
		exportFile = new byte[] {'P', 'K', 3, 4, 0, -1};
		File zip = new File(folder.getRoot(), "new_dir/export.zip");
		Map<String, Object> globalMap = new HashMap<>();
		runExport(zip, globalMap);
		assertArrayEquals(exportFile, Files.readAllBytes(zip.toPath()));
		assertEquals(true, globalMap.get(EXPORT + "_HAS_RESULTS"));
		assertEquals(HEADER, requests.get("impex/export").get("scriptContent"));
	}

	@Test
	public void testExportFails() {
		exportResult = "<html><body><div class=\"impexResult\"><pre>INSERT_UPDATE Product # unknown attribute</pre></div></body></html>";
		File zip = new File(folder.getRoot(), "export.zip");
		Map<String, Object> globalMap = new HashMap<>();
		assertThrows(RuntimeException.class, () -> runExport(zip, globalMap));
		String message = (String) globalMap.get(EXPORT + "_ERROR_MESSAGE");
		assertTrue("ERROR_MESSAGE: " + message, message != null && message.contains("unknown attribute"));
		assertFalse(zip.exists());
	}

	private void runScript(Map<String, Object> globalMap) throws Exception {
		JetComponent component = load(SCRIPT);
		FakeNode node = component.createNode(SCRIPT);
		setConnection(node, false);
		node.setParam("SCRIPT", "\"println 'test'\nreturn 42\"");
		runJob("", component.generate(JetComponent.BEGIN, node) + "\n" + component.generate(JetComponent.MAIN, node) + "\nreturn null;\n", globalMap);
	}

	@Test
	public void testScript() throws Exception {
		scriptResult = "{\"executionResult\":\"42\",\"outputText\":\"test\",\"stacktraceText\":\"\"}";
		Map<String, Object> globalMap = new HashMap<>();
		runScript(globalMap);
		assertEquals("println 'test'\nreturn 42", requests.get("scripting/execute").get("script"));
		assertEquals("42", globalMap.get(SCRIPT + "_EXEC_RESULT"));
		assertEquals("test", globalMap.get(SCRIPT + "_OUTPUT_TEXT"));
		assertEquals(false, globalMap.get(SCRIPT + "_HAS_ERRORS"));
	}

	@Test
	public void testScriptFails() {
		scriptResult = "{\"executionResult\":\"\",\"outputText\":\"\",\"stacktraceText\":\"groovy.lang.MissingPropertyException\"}";
		Map<String, Object> globalMap = new HashMap<>();
		assertThrows(RuntimeException.class, () -> runScript(globalMap));
		assertEquals(true, globalMap.get(SCRIPT + "_HAS_ERRORS"));
		String message = (String) globalMap.get(SCRIPT + "_ERROR_MESSAGE");
		assertTrue("ERROR_MESSAGE: " + message, message != null && message.contains("MissingPropertyException"));
	}

}
