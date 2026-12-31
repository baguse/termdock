package com.termux.terminal;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Bridges Termux's {@link TerminalSession} and {@link TerminalEmulator} to an external
 * SSH/PTY byte stream without spawning a local subprocess via JNI.
 */
public final class SshTerminalSessionBridge {

    public interface OutgoingBytesListener {
        void onOutgoingBytes(byte[] bytes);
    }

    private final TerminalSession session;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Thread inputPumpThread;
    private final Object outputLock = new Object();
    private final ByteArrayOutputStream pendingOutput = new ByteArrayOutputStream(8192);
    private boolean drainScheduled = false;
    private final Runnable drainOutputRunnable = this::drainPendingOutput;
    private volatile boolean closed = false;

    public SshTerminalSessionBridge(
        int initialCols,
        int initialRows,
        TerminalSessionClient client,
        OutgoingBytesListener listener
    ) {
        this.session = new TerminalSession(
            "",
            "",
            new String[0],
            new String[0],
            TerminalEmulator.DEFAULT_TERMINAL_TRANSCRIPT_ROWS,
            client
        );
        this.session.mShellPid = 1;
        this.session.mEmulator = new TerminalEmulator(
            this.session,
            Math.max(1, initialCols),
            Math.max(1, initialRows),
            12,
            24,
            null,
            client
        );

        this.inputPumpThread = new Thread(() -> {
            byte[] buffer = new byte[4096];
            while (!closed) {
                int read = session.mTerminalToProcessIOQueue.read(buffer, true);
                if (read < 0) break;
                if (read > 0) {
                    listener.onOutgoingBytes(Arrays.copyOf(buffer, read));
                }
            }
        }, "TermuxTerminalInputPump");
        this.inputPumpThread.setDaemon(true);
        this.inputPumpThread.start();
    }

    public TerminalSession getSession() {
        return session;
    }

    public TerminalEmulator getEmulator() {
        return session.mEmulator;
    }

    public int getColumns() {
        TerminalEmulator emu = session.mEmulator;
        return emu != null ? Math.max(1, emu.mColumns) : 80;
    }

    public int getRows() {
        TerminalEmulator emu = session.mEmulator;
        return emu != null ? Math.max(1, emu.mRows) : 24;
    }

    public void appendOutput(byte[] bytes, int length) {
        if (closed || length <= 0) return;
        boolean shouldPost = false;
        synchronized (outputLock) {
            if (closed) return;
            pendingOutput.write(bytes, 0, length);
            if (!drainScheduled) {
                drainScheduled = true;
                shouldPost = true;
            }
        }
        if (shouldPost) {
            mainHandler.post(drainOutputRunnable);
        }
    }

    private void drainPendingOutput() {
        byte[] chunk;
        synchronized (outputLock) {
            drainScheduled = false;
            if (closed || pendingOutput.size() == 0) {
                pendingOutput.reset();
                return;
            }
            chunk = pendingOutput.toByteArray();
            pendingOutput.reset();
        }
        TerminalEmulator emu = session.mEmulator;
        if (emu != null) {
            emu.append(chunk, chunk.length);
            session.notifyScreenUpdate();
        }
    }

    public void resize(int columns, int rows) {
        if (closed) return;
        int cols = Math.max(1, columns);
        int r = Math.max(1, rows);
        mainHandler.post(() -> {
            if (closed) return;
            TerminalEmulator emu = session.mEmulator;
            if (emu != null) {
                emu.resize(cols, r, 12, 24);
                session.notifyScreenUpdate();
            }
        });
    }

    public void applyColors(int bgArgb, int fgArgb) {
        mainHandler.post(() -> {
            TerminalEmulator emu = session.mEmulator;
            if (emu != null) {
                emu.mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND] = bgArgb;
                emu.mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND] = fgArgb;
                emu.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] = fgArgb;
                session.notifyScreenUpdate();
            }
        });
    }

    public void close() {
        if (closed) return;
        closed = true;
        mainHandler.removeCallbacks(drainOutputRunnable);
        synchronized (outputLock) {
            pendingOutput.reset();
            drainScheduled = false;
        }
        session.mShellPid = 0;
        session.mTerminalToProcessIOQueue.close();
        session.mProcessToTerminalIOQueue.close();
        inputPumpThread.interrupt();
    }
}
