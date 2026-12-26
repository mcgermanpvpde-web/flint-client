// Fluessiges Glas: Zeichnet die Szene und darin alle Glasflaechen der Oberflaeche in einem Durchgang.
// Nahe Flaechen verschmelzen wie Tropfen, der Rand bricht das Bild dahinter, Kanten glaenzen zum Licht und zur Maus.
// Nach Aenderungen: python -I dev/glas.py   (macht daraus glas.ps)
sampler2D bild : register(s0);
float4 fenster : register(c0);   // Breite, Hoehe, Maus x, Maus y
float4 kasten[9] : register(c1); // Mitte x, y, halbe Breite, halbe Hoehe. 0 = Tropfen auf dem Glas, 5 = Spielen
float4 art[9] : register(c10);   // Eckenradius, Milch, Glut, sichtbar

static const float K = 15, RAND = 24;

// Abstand zum Rand (innen negativ), n = Richtung nach aussen
float box(float2 p, float4 k, float rund, out float2 n)
{
    float2 v = p - k.xy, q = abs(v) - k.zw + rund, m = max(q, 0);
    float l = length(m);
    n = (v < 0 ? -1 : 1) * (l > .001 ? m / max(l, .001) : q.x > q.y ? float2(1, 0) : float2(0, 1));
    return l + min(max(q.x, q.y), 0) - rund;
}

float glanz(float d, float2 n) { return smoothstep(1.9, 0, abs(d + 1)) * (.2 + .7 * pow(abs(dot(n, float2(.5, .866))), 3)); }

float4 main(float2 uv : TEXCOORD0) : COLOR0
{
    float2 p = uv * fenster.xy, n = 0, ni, nf = 0, zurMaus = p - fenster.zw;
    float d = 1000, milch = 0, glut = 0, feuer = 0;
    [unroll] for (int i = 1; i < 9; i++)
    {
        float e = box(p, kasten[i], art[i].x, ni) + (1 - art[i].w) * 2000;
        if (i == 5) { feuer = e; nf = ni; }
        float h = saturate(.5 + .5 * (d - e) / K);
        d = lerp(d, e, h) - K * h * (1 - h);
        n = lerp(n, ni, h); milch = lerp(milch, art[i].y, h); glut = lerp(glut, art[i].z, h);
    }
    float db = box(p, kasten[0], art[0].x, ni), tropfen = saturate(.5 - db) * art[0].w, nah = exp(-dot(zurMaus, zurMaus) / 52000);

    float schatten = saturate(1 - d / 30);
    float3 aussen = tex2Dlod(bild, float4(uv, 0, 0)).rgb * (1 - .34 * schatten * schatten) + float3(1, .38, .08) * .5 * art[5].z * exp(-max(feuer, 0) / 30);

    [branch] if (d > .5) return float4(aussen, 1); // der groesste Teil des Bildes ist kein Glas

    float tiefe = saturate(1 + d / RAND), bruch = tiefe * tiefe * tiefe;
    float2 weg = -n * bruch * 38 - ni * pow(saturate(1 + db / 13), 2) * 12 * tropfen;
    float radius = lerp(2, 17, milch);
    float3 summe = 0, gewicht = 0;
    float2 dreh = float2(1, 0);
    float proben = lerp(10, 26, milch);
    [loop] for (int j = 0; j < 26; j++)
    {
        [branch] if (j >= proben) break;
        float c = frac(j * .618034);
        float3 w = lerp(1, saturate(1.15 - 2 * abs(c - float3(0, .5, 1))), saturate(bruch * 2)); // am Rand laufen die Farben auseinander
        float2 s = p + weg * (1 + (c - .5) * .5) + dreh * sqrt((j + .5) / proben) * radius;
        summe += tex2Dlod(bild, float4(s / fenster.xy, 0, 0)).rgb * w; gewicht += w;
        dreh = float2(dreh.x * -.737369 - dreh.y * .675490, dreh.x * .675490 + dreh.y * -.737369); // goldener Winkel
    }
    float3 farbe = summe / gewicht;
    float grau = dot(farbe, float3(.3, .59, .11));
    farbe = lerp(grau, farbe, 1.5) * lerp(1, .5, grau);                          // satter, helle Stellen gedaempft, damit weisse Schrift lesbar bleibt
    farbe = lerp(farbe, float3(.045, .055, .09), .22 + .5 * milch) + .035;
    farbe += tropfen * .15;
    float3 lava = lerp(float3(1, .74, .30), float3(1, .36, .08), saturate((p.y - kasten[5].y) / max(kasten[5].w, 1) * .5 + .5));
    farbe = lerp(farbe, lava * (.86 + .5 * grau), max(saturate(glut), saturate(.5 - feuer)) * .9); // liegt Spielen auf einer grossen Flaeche, gluehen trotzdem Knopf und Rand
    farbe += glanz(feuer, nf) + float3(1, .38, .08) * .35 * art[5].z * saturate(1 - feuer / 26) * step(0, feuer);
    farbe += glanz(d, n) * (.75 + .7 * nah) + bruch * .07 + nah * .045 + tropfen * glanz(db, ni) * .8;
    return float4(lerp(aussen, farbe, saturate(.5 - d)), 1);
}
