package dev.masterji.desktop.windows;

import com.sun.jna.platform.win32.User32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies the native queue without opening a browser, dialog or toast. */
@EnabledOnOs(OS.WINDOWS)
class PageActionsTest {
    /** A duplicate popup and two missing-directory replies must produce one action of each kind. */
    @Test
    void shellActionsAreDeferredAndSpacesRepliesRequireAnOutstandingRequest() {
        var alerts = new ArrayList<String>();
        var messages = new ArrayList<Integer>();
        try (var window = new NativeWindow()) {
            var handle = window.create(LaunchMode.WINDOW_TEST);
            var actions = new PageActions(handle, alerts::add);
            var target = URI.create("https://example.org/profile");
            window.run((owner, id, w, l) -> {
                if (id == PageActions.WM_OPEN_LINK || id == PageActions.WM_NO_SPACES) {
                    messages.add(id);
                }
                return User32.INSTANCE.DefWindowProc(owner, id, w, l);
            }, () -> {
                actions.activity("mj:no-spaces");
                actions.openExternal(target);
                actions.openExternal(target);
                actions.requestSpaces(() -> true);
                actions.activity("mj:no-spaces");
                actions.activity("mj:no-spaces");
                actions.activity("mj:message");
                User32.INSTANCE.PostQuitMessage(0);
            });
        }

        assertEquals(List.of(PageActions.WM_OPEN_LINK, PageActions.WM_NO_SPACES), messages);
        assertEquals(List.of("mj:message"), alerts);
    }
}
