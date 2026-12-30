package bgu.spl.net.impl.data;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class Database {

    private static final String SQL_HOST = "127.0.0.1";
    private static final int SQL_PORT = 7778;

    private static class Instance {
        static final Database instance = new Database();
    }

    private Database() {
    }

    public static Database getInstance() {
        return Instance.instance;
    }

    public void initSchema() {
        executeSql("CREATE TABLE IF NOT EXISTS users ("
                + "username TEXT PRIMARY KEY)");

        executeSql("CREATE TABLE IF NOT EXISTS logins ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "username TEXT NOT NULL, "
                + "login_time TEXT NOT NULL, "
                + "logout_time TEXT, "
                + "FOREIGN KEY (username) REFERENCES users(username))");

        executeSql("CREATE TABLE IF NOT EXISTS uploads ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "username TEXT NOT NULL, "
                + "filename TEXT NOT NULL, "
                + "upload_time TEXT NOT NULL, "
                + "FOREIGN KEY (username) REFERENCES users(username))");
    }

    public boolean userExists(String username) {
        String res = executeSql("SELECT username FROM users WHERE username = '" + escape(username) + "'");
        return !parseRows(res).isEmpty();
    }

    public void registerUser(String username) {
        executeSql("INSERT INTO users (username) VALUES ('" + escape(username) + "')");
    }

    public void recordLogin(String username) {
        executeSql("INSERT INTO logins (username, login_time, logout_time) "
                + "VALUES ('" + escape(username) + "', datetime('now'), NULL)");
    }

    public void recordLogout(String username) {
        String user = escape(username);
        executeSql("UPDATE logins SET logout_time = datetime('now') "
                + "WHERE id = (SELECT id FROM logins "
                + "WHERE username = '" + user + "' AND logout_time IS NULL "
                + "ORDER BY id DESC LIMIT 1)");
    }

    public void recordUpload(String username, String filename) {
        executeSql("INSERT INTO uploads (username, filename, upload_time) "
                + "VALUES ('" + escape(username) + "', '" + escape(filename) + "', datetime('now'))");
    }

    private String escape(String s) {
        return s.replace("'", "''"); // SQLite escapes single quotes by doubling them
    }

    private List<String[]> parseRows(String response) {
        String[] lines = response.split("\\r?\\n");
        List<String[]> rows = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isEmpty()) {
                continue;
            }
            String[] cols = lines[i].split("\t", -1);
            for (int j = 0; j < cols.length; j++) {
                if ("NULL".equals(cols[j])) {
                    cols[j] = null;
                }
            }
            rows.add(cols);
        }
        return rows;
    }

    // synchronized so concurrent TPC/Reactor threads don't clash on SQLite
    private synchronized String executeSql(String sql) {
        try (Socket socket = new Socket(SQL_HOST, SQL_PORT);
             OutputStream out = socket.getOutputStream();
             InputStream in = new BufferedInputStream(socket.getInputStream())) {

            out.write(sql.getBytes(StandardCharsets.UTF_8));
            out.write(0);
            out.flush();

            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            int b;
            while ((b = in.read()) != -1 && b != 0) {
                buf.write(b);
            }

            String res = new String(buf.toByteArray(), StandardCharsets.UTF_8);
            if (!res.equals("SUCCESS") && !res.startsWith("SUCCESS\n") && !res.startsWith("SUCCESS\r\n")) {
                throw new RuntimeException("SQL error: " + res);
            }
            return res;
        } catch (IOException e) {
            throw new RuntimeException("Failed talking to SQL server", e);
        }
    }
}