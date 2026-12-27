// Ported from naczo5/Account-Switcher-with-Cookies (LGPL-3.0) for Mew Client 1.8.9.
// Upstream path: src/1.8.9-shared/java/ru/vidtu/iasfork/msauth/GetRequest.java
package me.eldodebug.soar.management.account.cookie;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class GetRequest {
	public HttpURLConnection conn;
	public GetRequest(String uri) throws Exception {
		conn = (HttpURLConnection) new URL(uri).openConnection();
		conn.setInstanceFollowRedirects(false);
		// HttpURLConnection defaults to infinite timeouts, which can hang the import forever.
		conn.setConnectTimeout(15000);
		conn.setReadTimeout(15000);
		conn.setRequestMethod("GET");
	}
	
	public GetRequest header(String key, String value) {
		conn.setRequestProperty(key, value);
		return this;
	}
	
	public void get() throws IOException {
		conn.connect();
	}
	
	public int response() throws IOException {
		return conn.getResponseCode();
	}

	public String location() {
		return conn.getHeaderField("Location");
	}
	
	public String body() throws IOException {
		StringBuilder sb = new StringBuilder();
		Reader r = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8);
		int i;
		while ((i = r.read()) >= 0) {
			sb.append((char)i);
		}
		r.close();
		return sb.toString();
	}
}
