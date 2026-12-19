package de.jlo.talendcomp.hac;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.talend.core.model.metadata.IMetadataColumn;
import org.talend.core.model.metadata.types.JavaTypesManager;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import de.jlo.talendcomp.javajet.JavaSourceCompiler;
import de.jlo.talendcomp.javajet.JetComponent;
import de.jlo.talendcomp.javajet.mock.FakeConnection;
import de.jlo.talendcomp.javajet.mock.FakeMetadataTable;
import de.jlo.talendcomp.javajet.mock.FakeNode;
import de.jlo.talendcomp.javajet.mock.FakeProcess;

/**
 * Generates the job code of tSAPHybrisHacFlexibleSearch, compiles it and runs it against
 * a local HTTP server which answers like the Hybris Admin Console.
 */
public class TestFlexibleSearchGenerated {

	private static final String CID = "tSAPHybrisHacFlexibleSearch_1";

	private HttpServer server;
	private volatile String queryResult;
	private volatile String authorization;

	@Before
	public void startServer() throws Exception {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			exchange.getRequestBody().readAllBytes();
			authorization = exchange.getRequestHeaders().getFirst("Authorization");
			boolean execute = exchange.getRequestURI().getPath().endsWith("/flexsearch/execute");
			byte[] body = (execute ? queryResult : "<html><input name=\"_csrf\" value=\"token\"></html>").getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", execute ? "application/json;charset=UTF-8" : "text/html;charset=UTF-8");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	@After
	public void stopServer() {
		server.stop(0);
	}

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
		FakeProcess process = new FakeProcess("hac_job");
		FakeNode node = process.addNode(component.createNode(CID)).setSchema(schema);
		node.setParam("HYBRIS_ENDPOINT", "\"http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + "/hac\"");
		node.setParam("HYBRIS_LOGIN", "\"user\"");
		node.setParam("HYBRIS_PASSWORD", "\"dummy\"");
		node.setParam("QUERY", "\"SELECT {code} FROM {Product}\"");
		node.setParam("NEED_HTACCESS_AUTH", htaccess);
		node.setParam("HTACCESS_LOGIN", "\"ht_user\"");
		node.setParam("HTACCESS_PASSWORD", "\"ht_dummy\"");
		FakeNode target = process.addNode(new FakeNode("tLogRow_1", "tLogRow")).setSchema(schema.copy("tLogRow_1"));
		FakeConnection.connect(node, target, "row1");
		StringBuilder fields = new StringBuilder();
		StringBuilder copy = new StringBuilder();
		for (IMetadataColumn col : schema.getListColumns()) {
			fields.append("public ").append(JavaTypesManager.getTypeToGenerate(col.getTalendType(), col.isNullable()))
					.append(" ").append(col.getLabel()).append(";\n");
			copy.append("values.put(\"").append(col.getLabel()).append("\", row1.").append(col.getLabel()).append(");\n");
		}
		String className = "HacJob" + System.nanoTime();
		String src = "package jobgen;\nimport java.math.BigDecimal;\nimport java.util.List;\n" // Studio adds these imports too
				+ "public class " + className + " implements java.util.function.Function<java.util.Map<String, Object>, Object> {\n"
				+ "public static class row1Struct {\n" + fields + "}\n"
				+ "public Object apply(java.util.Map<String, Object> globalMap) {\n"
				+ "try { return run(globalMap); } catch (Exception e) { throw new RuntimeException(e); }\n}\n"
				+ "private Object run(java.util.Map<String, Object> globalMap) throws Exception {\n"
				+ "java.util.List<java.util.Map<String, Object>> result = new java.util.ArrayList<>();\n"
				+ "row1Struct row1 = new row1Struct();\n"
				+ component.generate(JetComponent.BEGIN, node) + "\n"
				+ "java.util.Map<String, Object> values = new java.util.HashMap<>();\n" + copy + "result.add(values);\n"
				+ component.generate(JetComponent.END, node) + "\n"
				+ "return result;\n}\n}\n";
		return (List<Map<String, Object>>) ((Function<Map<String, Object>, Object>) new JavaSourceCompiler()
				.compile("jobgen." + className, src).getDeclaredConstructor().newInstance()).apply(globalMap);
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
