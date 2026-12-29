package dev.masterji.desktop.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import dev.masterji.desktop.MasterJi;
import dev.masterji.desktop.session.DesktopSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongToAnyOf;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/** Protects the domain packages from platform dependencies and limits where native code can run. */
@AnalyzeClasses(packagesOf = MasterJi.class, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    /** Application namespace containing only the entry point and package metadata. */
    private static final String ROOT = "dev.masterji.desktop";

    /** Session state and its view boundary. */
    private static final String SESSION = ROOT + ".session..";

    /** URL classification and sign-in policy. */
    private static final String NAVIGATION = ROOT + ".navigation..";

    /** Local recovery screen and hit testing. */
    private static final String UI = ROOT + ".ui..";

    /** Native Windows adapter. */
    private static final String WINDOWS = ROOT + ".windows..";

    /** WebView2 and its COM bridge. */
    private static final String WEBVIEW = ROOT + ".webview..";

    /** Keeps production types in responsibility-specific packages. */
    @ArchTest
    static final ArchRule onlyEntryPointLivesAtRoot =
            classes().that().resideInAPackage(ROOT)
                    .and().doNotHaveSimpleName("package-info")
                    .should().be(MasterJi.class);

    /** Prevents circular dependencies between components. */
    @ArchTest
    static final ArchRule packagesAreAcyclic =
            slices().matching(ROOT + ".(*)..").should().beFreeOfCycles();

    /** Keeps decision logic testable without a Windows host. */
    @ArchTest
    static final ArchRule sessionAndNavigationAreIndependentOfPlatformAndFrameworks =
            classes().that().resideInAnyPackage(SESSION, NAVIGATION)
                    .should().onlyDependOnClassesThat(
                            resideInAnyPackage(SESSION, NAVIGATION, "java.lang..", "java.util..", "java.net")
                                    .or(belongToAnyOf(NotNull.class, Nullable.class))
                                    .onResultOf(JavaClass::getBaseComponentType));

    /** Makes the URL policy independent of mutable session state. */
    @ArchTest
    static final ArchRule navigationDoesNotDependOnSessionState =
            noClasses().that().resideInAPackage(NAVIGATION)
                    .should().dependOnClassesThat().resideInAPackage(SESSION);

    /** Separates release discovery from platform delivery. */
    @ArchTest
    static final ArchRule updatesAreIndependentOfTheBrowserAndWindows =
            noClasses().that().resideInAPackage(ROOT + ".updates..")
                    .should().dependOnClassesThat().resideInAnyPackage(WINDOWS, WEBVIEW, SESSION, NAVIGATION, UI);

    /** Keeps the page bridge independent of release checks. */
    @ArchTest
    static final ArchRule theWebPageCannotTriggerUpdateChecks =
            noClasses().that().resideInAPackage(WEBVIEW)
                    .should().dependOnClassesThat().resideInAPackage(ROOT + ".updates..");

    /** Ensures the browser delegates decisions through its event interface. */
    @ArchTest
    static final ArchRule browserCommunicatesThroughCallbacks =
            noClasses().that().resideInAPackage(WEBVIEW)
                    .should().dependOnClassesThat().resideInAnyPackage(WINDOWS, UI, SESSION, NAVIGATION);

    /** Restricts JNA access to the two platform adapters. */
    @ArchTest
    static final ArchRule nativeAccessIsConfinedToWindowsAndWebView =
            noClasses().that().resideOutsideOfPackages(WINDOWS, WEBVIEW)
                    .should().dependOnClassesThat().resideInAPackage("com.sun.jna..");

    /** Keeps native window registration and dispatch independent of page or product features. */
    @ArchTest
    static final ArchRule nativeWindowOnlyOwnsPlatformResources =
            noClasses().that().haveSimpleName("NativeWindow")
                    .should().dependOnClassesThat().resideInAnyPackage(SESSION, WEBVIEW, UI, NAVIGATION,
                            ROOT + ".notifications..", ROOT + ".updates..");

    /** The desktop router must delegate WebView2 operations to the browser host. */
    @ArchTest
    static final ArchRule windowRouterDoesNotOperateTheBrowserDirectly =
            noClasses().that().haveSimpleName("DesktopWindow")
                    .should().dependOnClassesThat().resideInAnyPackage(WEBVIEW, SESSION, UI);

    /** Restricts the local renderer to Java2D and the session state type. */
    @ArchTest
    static final ArchRule recoveryScreenOnlyNeedsSessionStateAndJava =
            classes().that().resideInAPackage(UI)
                    .should().onlyDependOnClassesThat(
                            belongToAnyOf(DesktopSession.State.class, NotNull.class, Nullable.class)
                                    .or(resideInAnyPackage(UI, "java.lang..", "java.awt..", "java.util.."))
                                    .onResultOf(JavaClass::getBaseComponentType));
}
