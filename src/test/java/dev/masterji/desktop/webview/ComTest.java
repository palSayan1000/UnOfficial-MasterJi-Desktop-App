package dev.masterji.desktop.webview;

import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.ptr.PointerByReference;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises callback slots through real JNA function pointers without starting WebView2. */
class ComTest {
    /** Environment completion interface used to exercise QueryInterface. */
    private static final String HANDLER_ID = "4E8A3389-C9D8-4BD2-B6B5-124FEE6CC14D";

    /** Checks both the returned pointer and the HRESULT for supported and unsupported interface IDs. */
    @Test
    void handlerAcceptsItsInterfaceAndRejectsUnknownIds() {
        var value = new AtomicLong();
        var callback = new Com.Handler(HANDLER_ID, (first, _) -> value.set(first), org.junit.jupiter.api.Assertions::fail);
        var out = new PointerByReference();
        assertEquals(0, Com.call(callback.address, 0, new GUID(HANDLER_ID), out));
        assertEquals(callback.address, out.getValue());
        assertEquals(1, Com.call(callback.address, 2));
        assertEquals(0x80004002, Com.call(callback.address, 0, new GUID(), out));
        assertNull(out.getValue());
        assertEquals(0, Com.call(callback.address, 3, 57L, null));
        assertEquals(57, value.get());
    }

    /** Balances QueryInterface and AddRef against the Java-owned reference. */
    @Test
    void unknownInterfaceReferenceCanBeRetainedAndReleased() {
        var handler = new Com.Handler(HANDLER_ID, (_, _) -> {}, org.junit.jupiter.api.Assertions::fail);
        var out = new PointerByReference();
        var unknown = new GUID("00000000-0000-0000-C000-000000000046");
        assertEquals(0, Com.call(handler.address, 0, unknown, out));
        assertEquals(handler.address, out.getValue());
        assertEquals(3, Com.call(handler.address, 1));
        assertEquals(2, Com.call(handler.address, 2));
        assertEquals(1, Com.call(handler.address, 2));
    }

    /** Ensures Java failures are reported to the host without escaping through a native callback. */
    @Test
    void callbackExceptionsAreReportedAndTranslatedToComFailure() {
        var failure = new IllegalStateException("controller closed");
        var reported = new AtomicReference<Throwable>();
        var handler = new Com.Handler(HANDLER_ID, (_, _) -> {
            throw failure;
        }, reported::set);
        assertEquals(0x80004005, Com.call(handler.address, 3, 0L, null));
        assertSame(failure, reported.get());
    }
}
