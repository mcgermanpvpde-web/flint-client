foreach (var h in new[] { "germanpvp.de", "hypixel.net", "mc.hypixel.net" }) { var u = System.Diagnostics.Stopwatch.StartNew(); Console.WriteLine($"{h} {FlintClient.Server.Löse(h, 0)}"); Console.WriteLine($"{h} {await FlintClient.Server.Frage(h, 0)} nach {u.ElapsedMilliseconds}"); }
foreach (var f in FlintClient.Server.Prüfe()) Console.WriteLine("FALSCH " + f);
