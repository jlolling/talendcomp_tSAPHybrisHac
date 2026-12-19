package de.jlo.talendcomp.hac;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import de.jlo.talendcomp.javajet.JetComponent;
import de.jlo.talendcomp.javajet.mock.FakeConnection;
import de.jlo.talendcomp.javajet.mock.FakeMetadataTable;
import de.jlo.talendcomp.javajet.mock.FakeNode;

/**
 * Generates the job code of tSAPHybrisHacFlexibleSearch, compiles it and runs it against
 * a local HTTP server which answers like the Hybris Admin Console.
 */
public class TestFlexibleSearchGenerated extends GeneratedJobTestBase {

	private static final String CID = "tSAPHybrisHacFlexibleSearch_1";

	private void setResult(List<String> headers, List<List<String>> rows) throws Exception {
		Map<String, Object> result = new HashMap<>();
		result.put("headers", headers);
		result.put("resultList", rows);
		queryResult = new ObjectMapper().writeValueAsString(result);
	}

	/**
	 * Runs the job
	 * @return the rows of the output flow
	 */
	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> runJob(FakeMetadataTable schema, boolean htaccess, Map<String, Object> globalMap) throws Exception {
		JetComponent component = JetComponent.load(Paths.get("src/main/components/tSAPHybrisHacFlexibleSearch"));
		FakeNode node = component.createNode(CID).setSchema(schema);
		setConnection(node, htaccess);
		node.setParam("QUERY", "\"SELECT {code} FROM {Product}\"");
		FakeNode target = new FakeNode("tLogRow_1", "tLogRow").setSchema(schema.copy("tLogRow_1"));
		FakeConnection.connect(node, target, "row1");
		return (List<Map<String, Object>>) runJob(struct("row1", schema),
				"java.util.List<java.util.Map<String, Object>> result = new java.util.ArrayList<>();\n"
				+ component.generate(JetComponent.BEGIN, node) + "\n"
				+ collect("row1", schema)
				+ component.generate(JetComponent.END, node) + "\n"
				+ "return result;\n", globalMap);
	}

	@Test
	public void testTypedColumns() throws Exception {
		setResult(List.of("p_code", "p_count", "p_price", "p_weight", "p_active", "p_created", "p_pk"),
				List.of(List.of("a &amp; b", "42", "0.1", "1.5", "t", "2024-12-25 12:30:15.5", "8796093054977")));
		FakeMetadataTable schema = new FakeMetadataTable("out")
				.addColumn("code", "id_String", true)
				.addColumn("count", "id_Integer", true)
				.addColumn("price", "id_BigDecimal", true)
				.addColumn("weight", "id_Double", true)
				.addColumn("active", "id_Boolean", true)
				.addColumn("created", "id_Date", true)
				.addColumn("pk", "id_Long", false);
		Map<String, Object> globalMap = new HashMap<>();
		List<Map<String, Object>> rows = runJob(schema, false, globalMap);
		assertEquals(1, rows.size());
		Map<String, Object> row = rows.get(0);
		assertEquals("a & b", row.get("code"));
		assertEquals(42, row.get("count"));
		assertEquals(new BigDecimal("0.1"), row.get("price"));
		assertEquals(1.5d, row.get("weight"));
		assertEquals(true, row.get("active"));
		assertEquals("2024-12-25 12:30:15.500", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format(row.get("created")));
		assertEquals(8796093054977L, row.get("pk"));
		assertEquals(1, globalMap.get(CID + "_NB_LINE"));
		assertNull("no htaccess configured", authorization);
	}

	@Test
	public void testWrongValuesFail() throws Exception {
		String[][] values = {{"id_Integer", "12abc"}, {"id_Integer", "99999999999"}, {"id_Double", "1,5"}, {"id_BigDecimal", "abc"}, {"id_Date", "31.02.2024"}};
		for (String[] v : values) {
			setResult(List.of("p_value"), List.of(List.of(v[1])));
			Map<String, Object> globalMap = new HashMap<>();
			assertThrows(v[0] + " " + v[1], RuntimeException.class,
					() -> runJob(new FakeMetadataTable("out").addColumn("value", v[0], true), false, globalMap));
			String message = (String) globalMap.get(CID + "_ERROR_MESSAGE");
			assertTrue("ERROR_MESSAGE: " + message, message != null && message.contains("column: value") && message.contains(v[1]));
		}
	}

	@Test
	public void testAliasWithUpperCaseLetters() throws Exception {
		setResult(List.of("ProductCode", "p_name"), List.of(List.of("4711", "Screw")));
		FakeMetadataTable schema = new FakeMetadataTable("out")
				.addColumn("ProductCode", "id_String", true)
				.addColumn("Name", "id_String", true);
		Map<String, Object> row = runJob(schema, false, new HashMap<>()).get(0);
		assertEquals("4711", row.get("ProductCode"));
		assertEquals("Screw", row.get("Name"));
	}

	@Test
	public void testHtaccess() throws Exception {
		setResult(List.of("p_code"), List.of(List.of("4711")));
		runJob(new FakeMetadataTable("out").addColumn("code", "id_String", true), true, new HashMap<>());
		assertTrue("Authorization: " + authorization, authorization != null && authorization.startsWith("Basic "));
	}

}
