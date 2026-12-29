package dev.masterji.desktop.webview;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary.StdCallCallback;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Small x64 COM adapter. Every call runs on the window's apartment thread. */
final class Com {
    /** Interface identifier supported by every COM callback. */
    private static final GUID UNKNOWN = new GUID("00000000-0000-0000-C000-000000000046");

    /** Groups the shared COM operations without owning a native object. */
    private Com() {}

    /** Dispatches a vtable slot with the interface pointer as the first argument. */
    static int call(@NotNull Pointer object, int slot, @Nullable Object @NotNull ... arguments) {
        Pointer function = object.getPointer(0).getPointer((long) slot * Native.POINTER_SIZE);
        Object[] values = new Object[arguments.length + 1];
        values[0] = object;
        System.arraycopy(arguments, 0, values, 1, arguments.length);
        return Function.getFunction(function, Function.ALT_CONVENTION).invokeInt(values);
    }

    /** Translates a failing HRESULT into an exception carrying the operation name and hexadecimal code. */
    static void check(@NotNull String operation, int result) {
        if (result < 0) {
            throw new IllegalStateException("%s failed (0x%08X)".formatted(operation, result));
        }
    }

    /** Copies a COM-allocated UTF-16 property and releases the native buffer even if decoding fails. */
    static @NotNull String readString(@NotNull Pointer object, int slot) {
        var value = new PointerByReference();
        check("Read WebView2 property", call(object, slot, value));
        Pointer string = value.getValue();
        if (string == null) return "";
        try {
            return string.getWideString(0);
        } finally {
            Ole32.INSTANCE.CoTaskMemFree(string);
        }
    }

    /** Native signature for {@code IUnknown.QueryInterface}. */
    interface Query extends StdCallCallback {
        /** Writes a supported interface pointer and takes a reference, or returns E_NOINTERFACE. */
        int invoke(@NotNull Pointer self, @NotNull Pointer id, @NotNull Pointer out);
    }

    /** Native signature shared by {@code AddRef} and {@code Release}. */
    interface Count extends StdCallCallback {
        /** Updates the retained reference count and returns its new value. */
        int invoke(@NotNull Pointer self);
    }

    /** WebView2 callback ABI on Windows x64. The first value holds an HRESULT or sender address. */
    interface Invoke extends StdCallCallback {
        /** Invokes the WebView2 callback and returns an HRESULT to native code. */
        int invoke(@NotNull Pointer self, long first, @Nullable Pointer second);
    }

    /** Java callback invoked while the borrowed native arguments remain valid. */
    @FunctionalInterface
    interface Action {
        /** Processes callback values synchronously on the owning apartment thread. */
        void run(long first, @Nullable Pointer second);
    }

    /** Owns the four COM callback slots and pins them while native references outlive the window. */
    static final class Handler {
        /** Handlers retained while native references outlive the Java owner. */
        private static final Set<Handler> PINNED = ConcurrentHashMap.newKeySet();

        /** Native function table kept alive with the handler. */
        private final Memory vtable = new Memory(4L * Native.POINTER_SIZE);

        /** COM interface pointer passed to WebView2. */
        final Memory address = new Memory(Native.POINTER_SIZE);

        /** Java ownership starts at one, with native references counted above it. */
        private final AtomicInteger references = new AtomicInteger(1);

        /** Strong references preventing collection of the native callback targets. */
        private final Callback[] entries;

        /** Pins the handler before granting another native reference. */
        private synchronized int addRef() {
            PINNED.add(this);
            return references.incrementAndGet();
        }

        /** Unpins the handler once only the original Java-owned reference remains. */
        private synchronized int releaseRef() {
            int count = references.decrementAndGet();
            if (count == 1) PINNED.remove(this);
            return count;
        }

        /** Builds an IUnknown-compatible callback for one interface ID and reports Java failures to the host. */
        // A Java failure must be translated to an HRESULT before returning to native code.
        @SuppressWarnings("java:S1181")
        Handler(@NotNull String iid, @NotNull Action action, @NotNull Consumer<Throwable> onError) {
            GUID type = new GUID(iid);
            Query query = (self, id, out) -> {
                GUID requested = new GUID(id);
                if (!UNKNOWN.equals(requested) && !type.equals(requested)) {
                    out.setPointer(0, null);
                    return 0x80004002; // E_NOINTERFACE
                }
                addRef();
                out.setPointer(0, self);
                return 0;
            };

            Count retain = _ -> addRef();
            Count release = _ -> releaseRef();
            Invoke invoke = (_, first, second) -> {
                try {
                    action.run(first, second);
                    return 0;
                } catch (Throwable failure) {
                    onError.accept(failure);
                    return 0x80004005;
                }
            };

            entries = new Callback[] {query, retain, release, invoke};
            for (int i = 0; i < entries.length; i++) {
                vtable.setPointer((long) i * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(entries[i]));
            }
            address.setPointer(0, vtable);
        }
    }
}
