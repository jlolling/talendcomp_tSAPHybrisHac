package de.jlo.talendcomp.hac;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import org.junit.After;
import org.junit.Before;
import org.talend.core.model.metadata.IMetadataColumn;
import org.talend.core.model.metadata.types.JavaTypesManager;

import com.sun.net.httpserver.HttpServer;

import de.jlo.talendcomp.javajet.JavaSourceCompiler;
import de.jlo.talendcomp.javajet.mock.FakeMetadataTable;
import de.jlo.talendcomp.javajet.mock.FakeNode;

/**
 * Compiles generated job code and runs it against a local HTTP server which answers
 * like the Hybris Admin Console. The answers are derived from the source code of jhac,
 * so this does not replace a test with a real Hybris system.
 */
public abstract class GeneratedJobTestBase {

	private HttpServer server;
	/** answers of the server */
	protected volatile String queryResult = "{\"headers\":[\"PK\"],\"resultList\":[]}"; // jhac tests the connection with a query
	protected volatile String scriptResult;
	protected volatile String importResult;
	protected volatile String exportResult;
	protected volatile byte[] exportFile;
	/** what the server has received */
	protected volatile String authorization;
	protected final Map<String, Map<String, String>> requests = new HashMap<>();

	@Before
	public void startServer() throws Exception {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			authorization = exchange.getRequestHeaders().getFirst("Authorization");
			String type = "text/html;charset=UTF-8";
			byte[] body = null;
			if ("POST".equals(exchange.getRequestMethod()) && path.startsWith("/hac/console/")) {
				path = path.substring("/hac/console/".length());
				requests.put(path, parseForm(request));
				String answer = null;
				if ("flexsearch/execute".equals(path)) {
					answer = queryResult;
					type = "application/json;charset=UTF-8";
				} else if ("scripting/execute".equals(path)) {
					answer = scriptResult;
					type = "application/json;charset=UTF-8";
				} else if ("impex/import".equals(path)) {
					answer = importResult;
				} else if ("impex/export".equals(path)) {
					answer = exportResult;
				}
				body = answer != null ? answer.getBytes(StandardCharsets.UTF_8) : null;
			} else if (path.startsWith("/hac/impex/")) {
				body = exportFile;
				type = "application/octet-stream";
			} else {
				body = "<html><input name=\"_csrf\" value=\"token\"></html>".getBytes(StandardCharsets.UTF_8);
			}
			exchange.getResponseHeaders().add("Content-Type", type);
			if (body != null) {
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} else {
				exchange.sendResponseHeaders(404, -1);
			}
			exchange.close();
		});
		server.start();
	}

	@After
	public void stopServer() {
		server.stop(0);
	}

	private static Map<String, String> parseForm(String form) {
		Map<String, String> result = new HashMap<>();
		for (String pair : form.split("&")) {
			String[] kv = pair.split("=", 2);
			result.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8), kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : null);
		}
		return result;
	}

	protected void setConnection(FakeNode node, boolean htaccess) {
		node.setParam("HYBRIS_ENDPOINT", "\"http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + "/hac\"");
		node.setParam("HYBRIS_LOGIN", "\"user\"");
		node.setParam("HYBRIS_PASSWORD", "\"dummy\"");
		node.setParam("NEED_HTACCESS_AUTH", htaccess);
		node.setParam("HTACCESS_LOGIN", "\"ht_user\"");
		node.setParam("HTACCESS_PASSWORD", "\"ht_dummy\"");
	}

	/** Declares the class and the variable for a flow */
	protected static String struct(String name, FakeMetadataTable schema) {
		StringBuilder sb = new StringBuilder("public static class " + name + "Struct {\n");
		for (IMetadataColumn col : schema.getListColumns()) {
			sb.append("public ").append(JavaTypesManager.getTypeToGenerate(col.getTalendType(), col.isNullable()))
					.append(" ").append(col.getLabel()).append(";\n");
		}
		return sb.append("}\nprivate " + name + "Struct " + name + " = new " + name + "Struct();\n").toString();
	}

	/** Adds the current record of the flow to the list result */
	protected static String collect(String name, FakeMetadataTable schema) {
		StringBuilder sb = new StringBuilder("java.util.Map<String, Object> values = new java.util.HashMap<>();\n");
		for (IMetadataColumn col : schema.getListColumns()) {
			sb.append("values.put(\"").append(col.getLabel()).append("\", ").append(name).append(".").append(col.getLabel()).append(");\n");
		}
		return sb.append("result.add(values);\n").toString();
	}

	/**
	 * Compiles and runs the job
	 * @param declarations members of the job class
	 * @param code the job code, must return the result
	 * @param globalMap
	 * @return the result of the code
	 */
	@SuppressWarnings("unchecked")
	protected static Object runJob(String declarations, String code, Map<String, Object> globalMap) throws Exception {
		String className = "HacJob" + System.nanoTime();
		String src = "package jobgen;\nimport java.math.BigDecimal;\nimport java.util.List;\n" // Studio adds these imports too
				+ "public class " + className + " implements java.util.function.Function<java.util.Map<String, Object>, Object> {\n"
				+ declarations
				+ "public Object apply(java.util.Map<String, Object> globalMap) {\n"
				+ "try { return run(globalMap); } catch (Exception e) { throw new RuntimeException(e); }\n}\n"
				+ "private Object run(java.util.Map<String, Object> globalMap) throws Exception {\n" + code + "}\n}\n";
		return ((Function<Map<String, Object>, Object>) new JavaSourceCompiler()
				.compile("jobgen." + className, src).getDeclaredConstructor().newInstance()).apply(globalMap);
	}

}
