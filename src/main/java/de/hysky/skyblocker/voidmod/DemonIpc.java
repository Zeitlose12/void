package de.hysky.skyblocker.voidmod;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Demon's own small Discord connection for the status ("Playing Demon"). Discord's connection point on Windows is
 * a named pipe that does one thing at a time: the library Skyblocker uses reads and writes on it at the same time,
 * which can leave the login to Discord waiting forever. Here everything runs on one thread, strictly in turn:
 * send a message, read Discord's answer, then the next one.
 */
public final class DemonIpc {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int OP_HANDSHAKE = 0;
	private static final int OP_FRAME = 1;
	private static final int OP_CLOSE = 2;
	private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Demon Discord");
		t.setDaemon(true);
		return t;
	});
	private static volatile @Nullable RandomAccessFile pipe;
	private static boolean logged;

	private DemonIpc() {}

	public static boolean isConnected() {
		return pipe != null;
	}

	/** Opens the pipe, logs in with the app id and waits for Discord's "ready" (at most 5 seconds). */
	public static boolean connect(long appId) {
		Future<Boolean> f = IO.submit(() -> open(appId));
		try {
			return f.get(5, TimeUnit.SECONDS);
		} catch (Exception _) {
			logOnce("Discord didn't answer the login within 5 seconds", null);
			// closing the pipe from here wakes the waiting read up, so the Discord thread is free again
			closeNow();
			f.cancel(true);
			return false;
		}
	}

	/** Sends the status; Discord's answer is read before anything else is sent. */
	public static void setActivity(JsonObject activity) {
		IO.execute(() -> {
			if (pipe == null) return;
			JsonObject args = new JsonObject();
			args.addProperty("pid", ProcessHandle.current().pid());
			args.add("activity", activity);
			JsonObject o = new JsonObject();
			o.addProperty("cmd", "SET_ACTIVITY");
			o.add("args", args);
			try {
				write(OP_FRAME, o);
				JsonObject answer = read();
				if (answer != null && "ERROR".equals(str(answer, "evt"))) logOnce("Discord refused the status: " + answer, null);
			} catch (IOException e) {
				logOnce("Discord connection lost", e);
				closeNow();
			}
		});
	}

	public static void close() {
		IO.execute(DemonIpc::closeNow);
	}

	private static boolean open(long appId) {
		closeNow();
		for (int i = 0; i < 10; i++) {
			RandomAccessFile f;
			try {
				f = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
			} catch (IOException _) {
				continue;
			}
			pipe = f;
			try {
				JsonObject hello = new JsonObject();
				hello.addProperty("v", 1);
				hello.addProperty("client_id", Long.toString(appId));
				write(OP_HANDSHAKE, hello);
				JsonObject answer = read();
				if (answer != null && "READY".equals(str(answer, "evt"))) {
					LOGGER.info("[Demon] Discord connected (pipe {}, app {})", i, appId);
					return true;
				}
				logOnce("Discord answered the login with: " + answer, null);
			} catch (IOException e) {
				logOnce("Discord login failed on pipe " + i, e);
			}
			closeNow();
			return false;
		}
		logOnce("no Discord pipe could be opened", null);
		return false;
	}

	private static void write(int op, JsonObject o) throws IOException {
		RandomAccessFile p = pipe;
		if (p == null) throw new IOException("not connected");
		o.addProperty("nonce", UUID.randomUUID().toString());
		byte[] data = o.toString().getBytes(StandardCharsets.UTF_8);
		ByteBuffer b = ByteBuffer.allocate(8 + data.length).order(ByteOrder.LITTLE_ENDIAN);
		b.putInt(op).putInt(data.length).put(data);
		p.write(b.array());
	}

	/** One message from Discord; a close message ends the connection. */
	private static @Nullable JsonObject read() throws IOException {
		RandomAccessFile p = pipe;
		if (p == null) throw new IOException("not connected");
		byte[] head = new byte[8];
		p.readFully(head);
		ByteBuffer h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
		int op = h.getInt();
		int len = h.getInt();
		if (len < 0 || len > 1 << 20) throw new IOException("bad message length " + len);
		byte[] data = new byte[len];
		p.readFully(data);
		JsonObject o = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
		if (op == OP_CLOSE) {
			logOnce("Discord closed the connection: " + o, null);
			closeNow();
			return null;
		}
		return o;
	}

	private static String str(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	private static void closeNow() {
		RandomAccessFile p = pipe;
		pipe = null;
		if (p != null) {
			try {
				p.close();
			} catch (IOException _) {
				// already closed
			}
		}
	}

	private static void logOnce(String what, @Nullable Throwable t) {
		if (logged) return;
		logged = true;
		if (t == null) LOGGER.warn("[Demon] Discord: {}", what);
		else LOGGER.warn("[Demon] Discord: {}", what, t);
	}

	/** Only Windows has the named pipe this talks to; elsewhere Skyblocker's own connection is used. */
	public static boolean supported() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}
}
