namespace FlintClient;

/// <summary>Beispiele für --selbsttest: gekürzte echte Berichte und die Meldungen der Mod-Loader</summary>
static class AbsturzProben
{
    static readonly ModDatei[] Mods =
    [
        M("modmenu-17.jar", "Mod Menu", "modmenu"), M("sodium.jar", "Sodium", "sodium"), M("iris.jar", "Iris", "iris"), M("fabric-api.jar", "Fabric API", "fabric-api"), M("dynamic-fps-3.11.4+minecraft-1.18.0-forge.jar", "Dynamic FPS", "dynamic_fps"),
        M("angelica.jar", "Angelica", "angelica"), M("kaputt-1.0.jar", "Kaputter Mod", "kaputt"), M("jm.jar", "JourneyMap", "journeymap"),
    ];
    static ModDatei M(string datei, string name, string id) => new(datei, name, [id], [id, id == "kaputt" ? "innen" : id]);
    static List<ModDatei> Wer(string datei) => datei switch { "org/kaputt/Kaputt.class" or "kaputt.mixins.json" => [Mods[6]], "doppelt/Ding.class" => [Mods[0], Mods[1]], "net/fabricmc/fabric/impl/Event.class" => [Mods[3]], _ => [] };

    const string Ende = "\n\nA detailed walkthrough of the error, its code path and all known details is as follows:\n---\n\n-- Head --\nStacktrace:\n\tat org.kaputt.Kaputt.nichtmehr(Kaputt.java:1)\n";
    static string Bericht(string fehler) => "---- Minecraft Crash Report ----\n// Oops.\n\nTime: 2026-12-25 22:53:53\nDescription: Unexpected error\n\n" + fehler + Ende;

    public static IEnumerable<string> Prüfe()
    {
        foreach (var (name, bericht, jvm, log, soll) in new (string, string, string, string, string)[]
        {
            ("Fabric, fehlt", "", "", "[17:01:02] [main/ERROR]: Incompatible mods found!\nnet.fabricmc.loader.impl.FormattedException: Some of your mods are incompatible with the game or each other!\nA potential solution has been determined, this may resolve your problem:\n\t - Install fabric-api, any version.\nMore details:\n\t - Mod 'Sodium' (sodium) 0.5.3 is incompatible with any version of mod 'Iris' (iris), but a matching version is present: 1.7.0!\n\t - Mod 'Mod Menu' (modmenu) 17.0.1 requires any version of fabric-api, which is missing!\n\tat net.fabricmc.loader.impl.FormattedException.ofLocalized(FormattedException.java:51)", "Fehlt modmenu-17.jar fabric-api"),
            ("Fabric, falsche Fassung", "", "", "\t - Mod 'Iris' (iris) 1.7.0 requires version 0.5.8 or later of mod 'Sodium' (sodium), but only the wrong version is present: 0.5.3!", "Fassung iris.jar"),
            ("Fabric, anderes Minecraft", "", "", "\t - Mod 'Kaputter Mod' (kaputt) 1.0 requires version 1.20 of 'Minecraft' (minecraft), but only the wrong version is present: 1.21.11!", "Fassung kaputt-1.0.jar"),
            ("Fabric, alter Lader", "", "", "\t - Mod 'Iris' (iris) 1.7.0 requires version 0.18 or later of mod 'Fabric Loader' (fabricloader), but only the wrong version is present: 0.16.10!", "Lader iris.jar"),
            ("Fabric, Streit", "", "", "\t - Mod 'Sodium' (sodium) 0.5.3 is incompatible with any version of mod 'Iris' (iris), but a matching version is present: 1.7.0!", "Streit sodium.jar iris.jar"),
            ("Fabric 2020", "", "", "\t - Mod modmenu requires any version of mod fabric, which is missing!", "Fehlt modmenu-17.jar fabric"),
            ("Fabric 2019", "", "", "net.fabricmc.loader.discovery.ModResolutionException: Could not find required mod: modmenu requires {fabric @ [*]}", "Fehlt modmenu-17.jar fabric"),
            ("Fabric, Startpunkt", Bericht("java.lang.RuntimeException: Could not execute entrypoint stage 'main' due to errors, provided by 'kaputt' at 'org.kaputt.Kaputt'!\n\tat net.fabricmc.loader.impl.FabricLoaderImpl.lambda$invokeEntrypoints$0(FabricLoaderImpl.java:409)"), "", "", "Mod kaputt-1.0.jar"),
            ("Forge, fehlt", "", "", "[main/ERROR] [net.minecraftforge.fml.loading.ModSorter/LOADING]: Missing or unsupported mandatory dependencies:\n\tMod ID: 'cloth_config', Requested by: 'journeymap', Expected range: '[11.0,)', Actual version: '[MISSING]'", "Fehlt jm.jar cloth_config"),
            ("NeoForge, fehlt", "-- Mod loading issue for: journeymap --\nDetails:\n\tMod file: /C:/x/jm.jar\n\tFailure message: Mod §ejourneymap§r requires §6curios§r §o9.0 or above§r\n\t\t§7Currently, §6curios§r§7 is §o§nnot installed§r\n", "", "", "Fehlt jm.jar curios"),
            ("Forge 1.18, beim Laden", Bericht("java.lang.Exception: Mod Loading has failed\n\tat net.minecraftforge.logging.CrashReportExtender.dumpModLoadingCrashReport(CrashReportExtender.java:55) ~[forge-1.18.1-39.1.0-universal.jar%2362!/:?] {re:classloading}") + "-- MOD dynamic_fps --\nDetails:\n\tCaused by 1: java.lang.NoClassDefFoundError: net/lostluma/battery/api/exception/LibraryLoadError\n\tMod File: dynamic-fps-3.11.4+minecraft-1.18.0-forge.jar\n\tFailure message: Dynamic FPS (dynamic_fps) has failed to load correctly\n\t\tjava.lang.reflect.InvocationTargetException: null", "", "", "Mod dynamic-fps-3.11.4+minecraft-1.18.0-forge.jar"),
            ("Forge 1.12, beim Laden", Bericht("net.minecraftforge.fml.common.LoaderExceptionModCrash: Caught exception from JourneyMap (journeymap)\nCaused by: java.lang.NullPointerException"), "", "", "Mod jm.jar"),
            ("Forge 1.7, fehlt", "", "", "cpw.mods.fml.common.MissingModsException: Mod journeymap (JourneyMap) requires [baubles@[1.0,)]", "Fehlt jm.jar baubles"),
            ("Forge, im Stapel", Bericht("java.lang.NullPointerException: null\n\tat java.util.Objects.requireNonNull(Objects.java:233) ~[?:?] {}\n\tat TRANSFORMER/dynamic_fps@3.11.4/dynamic_fps.impl.Mod.tick(Mod.java:215) ~[dynamic-fps-3.11.4+minecraft-1.18.0-forge.jar%2354!/:?] {re:mixin}"), "", "", "Mod dynamic-fps-3.11.4+minecraft-1.18.0-forge.jar"),
            ("Forge, verdächtig", Bericht("java.lang.NullPointerException: null\n\tat net.minecraft.client.Minecraft.tick(Minecraft.java:1)") + "\tSuspected Mods: \n\t\tJourneyMap (journeymap), Version: 5.9\n\t\tForge (forge), Version: 47\n", "", "", "Mod jm.jar"),
            ("Mixin", "", "", "[main/ERROR]: Mixin apply for mod kaputt failed kaputt.mixins.json:BarMixin from mod kaputt -> net.minecraft.class_310: org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException Critical injection failure", "Mod kaputt-1.0.jar"),
            ("Mixin ohne Kennung", "", "", "org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException: Critical injection failure: @Inject annotation on a could not find any targets in kaputt.mixins.json:BarMixin", "Mod kaputt-1.0.jar"),
            ("Klasse aus einem Mod", Bericht("java.lang.IllegalStateException: kaputt\n\tat net.fabricmc.fabric.impl.Event.run(Event.java:3)\n\tat org.kaputt.Kaputt$1.run(Kaputt.java:20)\n\tat net.minecraft.class_310.method_1574(class_310.java:1)"), "", "", "Mod kaputt-1.0.jar"),
            ("innerste Ursache", Bericht("java.lang.RuntimeException: außen\n\tat net.minecraft.class_310.handler$zza000$sodium$tick(class_310.java:1)\nCaused by: java.lang.IllegalStateException: innen\n\tat org.kaputt.Kaputt.run(Kaputt.java:20)"), "", "", "Mod kaputt-1.0.jar"),
            ("Flint selbst, mit Angelica dahinter", Bericht("java.lang.IndexOutOfBoundsException: 0\n\tat java.nio.DirectByteBuffer.put(DirectByteBuffer.java:306)\n\tat flint.game.Input$L2.lambda$point$0(Input.java:87)\n\tat org.lwjgl.input.Mouse.poll(Mouse.java:351)\n\tat net.minecraft.client.Minecraft.wrapWithCondition$zjc000$angelica$limitFPS(Minecraft.java:17021)"), "", "", "Flint"),
            ("Flint fehlt dem Spiel", Bericht("java.lang.NoClassDefFoundError: flint/Hooks\n\tat knot//org.lwjgl.sdl.SDLEvents.SDL_PollEvent(SDLEvents.java)\n\tat knot//net.minecraft.client.main.Main.main(Main.java:276)\nCaused by: java.lang.ClassNotFoundException: can't load class flint.Hooks at C:\\flint-dev.jar\n\tat net.fabricmc.loader.impl.launch.knot.KnotClassDelegate.loadClass(KnotClassDelegate.java:254)"), "", "", "Flint"),
            ("Flint reicht nur weiter", Bericht("java.lang.NullPointerException: x\n\tat net.minecraft.class_312.method_1600(class_312.java:1)\n\tat flint.game.Glfw.lambda$wrap$0(Glfw.java:5)"), "", "", "Unklar"),
            ("in zwei Mods", Bericht("java.lang.NullPointerException: x\n\tat doppelt.Ding.run(Ding.java:1)"), "", "", "Unklar"),
            ("nur Minecraft", Bericht("java.lang.NullPointerException\n\tat java.io.Reader.<init>(Reader.java:78)\n\tat net.minecraft.class_244.method_633(class_244.java:56)"), "", "", "Unklar"),
            ("nur erwähnt", "", "", "[Client thread/TRACE] [CleanMix]: Added class metadata for java/lang/OutOfMemoryError to metadata cache\n[main/INFO]: Mod 'Iris' (iris) ist da", "Unklar"),
            ("zu wenig Speicher", Bericht("java.lang.OutOfMemoryError: Java heap space\n\tat org.kaputt.Kaputt.run(Kaputt.java:20)"), "", "", "Speicher"),
            ("PC voll", "", "#\n# There is insufficient memory for the Java Runtime Environment to continue.\n# Native memory allocation (mmap) failed to map 268435456 bytes for G1 virtual space\n", "", "PcSpeicher"),
            ("AMD", "", Jvm("atio6axx.dll+0x1a2b3c"), "", "Treiber"), ("NVIDIA", "", Jvm("nvoglv64.dll+0x9f"), "", "Treiber"), ("Intel", "", Jvm("ig9icd64.dll+0x5a71"), "", "Treiber"), ("Intel neu", "", Jvm("igxelpicd64.dll+0x5a71"), "", "Treiber"),
            ("Overlay", "", Jvm("RTSSHooks64.dll+0x1"), "", "Programm"), ("fremde Bibliothek", "", Jvm("glfw.dll+0x1"), "", "Unklar"),
            ("nichts", "", "", "", "Unklar"),
        })
        {
            var b = Deuter.Deute(bericht, jvm, log, Mods, Wer); var ist = $"{b.Ursache} {string.Join(' ', b.Schuld.Select(t => t.Datei))} {b.Fehlt}".Replace("  ", " ").Trim();
            if (ist != soll) yield return $"Absturz {name}: {ist}";
        }
        if (Deuter.Deute("", Jvm("glfw.dll+0x1"), "java.lang.IllegalStateException: alt", Mods, Wer).Text.Contains("alt")) yield return "Absturz: fremder Fehler aus dem Protokoll";
        if (!Deuter.Deute(Bericht("java.lang.Exception: erster\n\tat java.io.Reader.x(R.java:1)\nCaused by: java.lang.NullPointerException"), "", "", Mods, Wer).Text.EndsWith(" java.lang.Exception: erster")) yield return "Absturz: Satz aus dem Bericht";
        if (Deuter.Text([0x4A, 0xFC, 0x72]) != "Jür" || Deuter.Text([0x4A, 0xC3, 0xBC, 0x72]) != "Jür") yield return "Absturz: Umlaute";
        const string geheim = "eyJhbGciOi.eyJzdWIi.SflKxw", id = "0123456789abcdef0123456789abcdef";
        foreach (var (roh, soll) in new[]
        {
            (@"at C:\Users\Max Muster\FlintClient\mods\a.jar", @"at C:\Users\***\FlintClient\mods\a.jar"), ("file:///C:/Users/max/x", "file:///C:/Users/***/x"), ("USERNAME=maxm\nPATH=C:\\Windows", "USERNAME=***\nPATH=C:\\Windows"), ("Hallo MAXM!", "Hallo ***!"), ("maxmilian", "maxmilian"),
            ("java_command: Main --username Spieler1 --accessToken geheim123 --version 1", "java_command: Main --username *** --accessToken *** --version 1"), ($"(Session ID is token:abc:{id})", "(Session ID is ***)"), ("x " + geheim + " y", "x *** y"), ("Connecting to mein.server.de, 25565", "Connecting to ***"), ("mail an a.b@example.org", "mail an ***"),
            ("at TRANSFORMER/sodium@0.5.3/me.Foo.run(Foo.java:1) ~[sodium-0.5.3.jar:?]", "at TRANSFORMER/sodium@0.5.3/me.Foo.run(Foo.java:1) ~[sodium-0.5.3.jar:?]"), ("class_746['Spieler1'/12]", "class_746['***'/12]"),
        }) if (Deuter.Säubere(roh, "maxm", "Spieler1", id) is var ist && ist != soll) yield return $"Säubern: {ist}";
    }

    static string Jvm(string wo) => $"#\n# A fatal error has been detected by the Java Runtime Environment:\n#\n#  EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ffb, pid=1, tid=2\n#\n# Problematic frame:\n# C  [{wo}]\n#\n";
}
