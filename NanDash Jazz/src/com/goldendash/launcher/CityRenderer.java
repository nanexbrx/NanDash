package com.goldendash.launcher;

import android.opengl.GLES30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Menggambar kota (CityMesh) dan mobil dengan OpenGL ES 3. Semua metode dipanggil dari thread yang memegang konteks
 * GL. Tiga pandangan: dari belakang mobil (3D), dari atas (navigasi/datar), dan mobil berputar saat menunggu GPS.
 */
final class CityRenderer {
    static final String VERT = "#version 300 es\nprecision highp float;\n"
            + "layout(location=0) in vec3 a;layout(location=1) in float j;layout(location=2) in vec3 b;uniform mat4 vp;uniform vec3 sk,ps;uniform float r;"
            + "uniform vec3 wn[9];uniform vec3 wr;uniform float kt;out vec3 w,nn;flat out vec3 ww;flat out float jj;\n"
            + "void main(){jj=kt>.5?j:-1.;vec3 q=a*sk;q=vec3(q.x*cos(r)+q.z*sin(r),q.y,-q.x*sin(r)+q.z*cos(r))+ps;w=q;vec3 g=b*sk;nn=vec3(g.x*cos(r)+g.z*sin(r),g.y,-g.x*sin(r)+g.z*cos(r));"
            + "ww=kt>.5?wn[int(j+.5)]:wr;gl_Position=vp*vec4(q,1);}";
    static final String FRAG = "#version 300 es\nprecision highp float;\n"
            + "in vec3 w,nn;flat in vec3 ww;flat in float jj;uniform vec3 lz;uniform float lg;uniform vec3 kb,mt,mb,ar;"
            + "uniform float ml,kl,dt,jk,kt,hs;uniform vec2 of;out vec4 o;\n"
            + "float h2(vec2 p){return fract(sin(dot(mod(p,97.),vec2(12.71,31.17)))*437.585);}\n"
            + "void main(){\n"
            + "if(dt>.5){o=vec4(ww,1);return;}\n"
            + "if(lg>.5){float y=clamp((w.y-mt.y)/length(w.xz-mt.xz)*7.,0.,1.);o=vec4(mix(kb,lz,pow(y,.6)),1);return;}\n"
            + "vec3 v=normalize(mt-w),n=normalize(hs>.5?nn:cross(dFdx(w),dFdy(w))+vec3(0,1e-6,0));if(dot(n,v)<0.)n=-n;\n"
            + "vec3 L=normalize(vec3(.55,.9,.35));float d=max(0.,dot(n,L));vec3 c=ww*mix(.66+.42*d,.55+.55*d,ml);\n"
            // Dinding: makin ke bawah makin gelap, jendela menyala acak saat malam.
            + "if(jj>2.5&&jj<3.5){float up=smoothstep(-1.,13.,w.y);c*=mix(.62,1.08,up);vec2 tg=normalize(vec2(-n.z,n.x)+vec2(1e-5,0));"
            + "float s=dot(w.xz+of,tg);vec2 q=vec2(s/2.5,w.y/3.1),f=fract(q),i=floor(q);vec2 aa=fwidth(q)*1.2+1e-4;"
            + "float jd=smoothstep(.2-aa.x,.2+aa.x,f.x)*(1.-smoothstep(.8-aa.x,.8+aa.x,f.x))*smoothstep(.28-aa.y,.28+aa.y,f.y)"
            + "*(1.-smoothstep(.78-aa.y,.78+aa.y,f.y))*(1.-smoothstep(.2,.55,max(aa.x,aa.y)));"
            + "float ny=step(.86,h2(i+floor(tg*7.)));c=mix(c,ml>.5?mix(c*.8,vec3(1.,.78,.48)*(.4+.25*h2(i.yx+3.)),ny)"
            + ":mix(c*.72,vec3(.42,.5,.58),.25),jd);}\n"
            + "if(jj>7.5)c=ww;\n"
            + "if(kl>0.){vec3 r=reflect(-L,n);c+=kl*(pow(max(0.001,dot(r,v)),24.)*.7+pow(max(0.,1.-max(0.,dot(n,v))),3.)*.3);"
            // Pantulan langit di bodi dan kaca.
            + "vec3 e=reflect(-v,n);c+=kl*mix(vec3(.10,.10,.11),vec3(.30,.34,.40),1.-ml)*smoothstep(-.05,.75,e.y);}\n"
            // Bayangan mobil dan sorot lampu di jalan.
            + "if(kt>.5&&w.y<.6){vec2 q=w.xz-mb.xz;float f=dot(q,ar.xz),s=dot(q,vec2(-ar.z,ar.x));"
            + "c*=1.-.45*(1.-smoothstep(.5,1.4,length(vec2(s/2.9,f/6.2))));"
            + "if(ml>.5)c+=vec3(1.,.95,.82)*smoothstep(5.,9.,f)*exp(-max(f,0.)*.035)*(1.-smoothstep(max(f,0.)*.05,3.+max(f,0.)*.2,abs(s)))*.3;}\n"
            + "o=vec4(mix(c,kb,smoothstep(jk*.38,jk,length(w-mt))),1);}";

    /** Keadaan satu gambar; posisi dalam meter relatif terhadap pusat mesh. */
    static final class Frame {
        /** 0 = kamera biasa, 1 = kamera sedikit naik. */
        float rise;
        float x, z, heading, time;
        boolean gps, flat, night;
        /** Pusat mesh terhadap titik tetap, supaya pola jendela tidak berubah saat mesh dibuat ulang. */
        float offX, offZ;
        /** Setengah lebar pandangan datar, meter. */
        float span = 110;
        /** Jalur biru (x, z, ...) sampai belokan, lalu memudar; null = tidak ada. */
        float[] route;
        float turn;
    }

    private static final String[] NAMES = {"vp", "sk", "ps", "r", "wn", "wr", "kt", "kb", "mt", "mb", "ar", "ml", "kl", "dt", "jk", "lz", "lg", "of", "hs"};
    private static final int VP = 0, SK = 1, PS = 2, R = 3, WN = 4, WR = 5, KT = 6, KB = 7, MT = 8, MB = 9, AR = 10,
            ML = 11, KL = 12, DT = 13, JK = 14, LZ = 15, LG = 16, OF = 17, HS = 18;
    private static final float[] NIGHT = {.1f, .1f, .11f, .2f, .206f, .22f, .36f, .37f, .39f, .19f, .196f, .214f,
        .105f, .15f, .125f, .1f, .16f, .21f, .23f, .236f, .256f, .13f, .11f, .1f, .62f, .63f, .65f};
    private static final float[] DAY = {.7f, .7f, .7f, .8f, .81f, .82f, .87f, .875f, .885f, .67f, .68f, .7f,
        .53f, .64f, .51f, .46f, .6f, .7f, .75f, .757f, .77f, .34f, .29f, .25f, .97f, .97f, .97f};
    private static final float[] TIRE = {.045f, .045f, .05f}, HUB = {.03f, .03f, .035f}, RIM = {.62f, .64f, .67f}, CHROME = {.72f, .74f, .77f},
        GLASS = {.05f, .052f, .06f}, BLACK = {.04f, .04f, .045f}, PLATE = {.07f, .07f, .075f}, LAMP = {1.7f, 1.65f, 1.5f}, LENS = {.6f, .63f, .67f};

    private static final class Shape {
        int vao, n;
    }

    private final int[] u = new int[NAMES.length];
    private final float[] vp = new float[16], tmp = new float[16], view = new float[16];
    private int program;
    private Shape cube;
    private Shape[] body, wheel;
    private int cityVao, cityVbo, cityFlat, cityTotal, lineVao, lineVbo;
    private float shine;

    /** Lempar RuntimeException bila GPU menolak programnya; pemanggil pindah ke peta tanpa GL. */
    void init() {
        program = GLES30.glCreateProgram();
        GLES30.glAttachShader(program, shader(GLES30.GL_VERTEX_SHADER, VERT));
        GLES30.glAttachShader(program, shader(GLES30.GL_FRAGMENT_SHADER, FRAG));
        GLES30.glLinkProgram(program);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("link: " + GLES30.glGetProgramInfoLog(program));
        GLES30.glUseProgram(program);
        for (int i = 0; i < u.length; i++) u[i] = GLES30.glGetUniformLocation(program, NAMES[i]);

        cube = shape(box());
        body = shapes(CarMesh.body());
        wheel = shapes(CarMesh.wheel());

        int[] a = new int[2], b = new int[2];
        GLES30.glGenVertexArrays(2, a, 0);
        GLES30.glGenBuffers(2, b, 0);
        cityVao = a[0];
        cityVbo = b[0];
        lineVao = a[1];
        lineVbo = b[1];
        GLES30.glBindVertexArray(cityVao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cityVbo);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_SHORT, false, 8, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_SHORT, false, 8, 6);
        GLES30.glBindVertexArray(lineVao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, lineVbo);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        check("init");
    }

    private static int shader(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("shader: " + GLES30.glGetShaderInfoLog(s));
        return s;
    }

    static void check(String where) {
        int e = GLES30.glGetError();
        if (e != GLES30.GL_NO_ERROR) throw new IllegalStateException("GL " + where + " 0x" + Integer.toHexString(e));
    }

    void setMesh(CityMesh m) {
        ByteBuffer b = ByteBuffer.allocateDirect(Math.max(8, m.v.length * 2)).order(ByteOrder.nativeOrder());
        b.asShortBuffer().put(m.v);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cityVbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, m.v.length * 2, b, GLES30.GL_STATIC_DRAW);
        cityFlat = m.flat;
        cityTotal = m.total;
        check("mesh");
    }

    // --- Bentuk dasar ---

    /** Balok selebar 1 di tengah x dan z, y dari 0 sampai 1. */
    private static float[] box() {
        float[] o = new float[36 * 3];
        int[][] f = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}, {2, 3, 7, 6}, {0, 1, 5, 4}};
        int k = 0;
        for (int[] q : f) {
            for (int i : new int[] {0, 1, 2, 0, 2, 3}) {
                o[k++] = (q[i] & 1) - .5f;
                o[k++] = q[i] >> 1 & 1;
                o[k++] = (q[i] >> 2) - .5f;
            }
        }
        return o;
    }

    private static FloatBuffer buffer(float[] f) {
        FloatBuffer b = ByteBuffer.allocateDirect(f.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(f).position(0);
        return b;
    }

    private static Shape shape(float[] f) {
        Shape s = new Shape();
        int[] id = new int[1];
        GLES30.glGenVertexArrays(1, id, 0);
        s.vao = id[0];
        GLES30.glBindVertexArray(s.vao);
        GLES30.glGenBuffers(1, id, 0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id[0]);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, f.length * 4, buffer(f), GLES30.GL_STATIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0);
        s.n = f.length / 3;
        return s;
    }

    /** Titik dengan normal sendiri: {x, y, z, nx, ny, nz}. */
    private static Shape[] shapes(float[][] m) {
        Shape[] o = new Shape[m.length];
        for (int i = 0; i < m.length; i++) {
            if (m[i].length == 0) continue;
            o[i] = shape(m[i]);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, 24, 12);
            o[i].n = m[i].length / 6;
        }
        return o;
    }

    private void draw(int vao, int n, float px, float py, float pz, float sx, float sy, float sz, float[] c, float rot, boolean materials) {
        if (n <= 0) return;
        GLES30.glBindVertexArray(vao);
        GLES30.glUniform3f(u[PS], px, py, pz);
        GLES30.glUniform3f(u[SK], sx, sy, sz);
        GLES30.glUniform3f(u[WR], c[0], c[1], c[2]);
        GLES30.glUniform1f(u[R], rot);
        GLES30.glUniform1f(u[KL], shine);
        GLES30.glUniform1f(u[KT], materials ? 1 : 0);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, n);
    }

    // --- Matriks ---

    static void multiply(float[] o, float[] a, float[] b) {
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                float s = 0;
                for (int k = 0; k < 4; k++) s += b[i * 4 + k] * a[k * 4 + j];
                o[i * 4 + j] = s;
            }
        }
    }

    static void look(float[] o, float ex, float ey, float ez, float tx, float ty, float tz, float ux, float uy, float uz) {
        float zx = ex - tx, zy = ey - ty, zz = ez - tz, l = (float) Math.sqrt(zx * zx + zy * zy + zz * zz);
        zx /= l;
        zy /= l;
        zz /= l;
        float xx = uy * zz - uz * zy, xy = uz * zx - ux * zz, xz = ux * zy - uy * zx;
        l = (float) Math.sqrt(xx * xx + xy * xy + xz * xz);
        xx /= l;
        xy /= l;
        xz /= l;
        float yx = zy * xz - zz * xy, yy = zz * xx - zx * xz, yz = zx * xy - zy * xx;
        float[] v = {xx, yx, zx, 0, xy, yy, zy, 0, xz, yz, zz, 0,
            -(xx * ex + xy * ey + xz * ez), -(yx * ex + yy * ey + yz * ez), -(zx * ex + zy * ey + zz * ez), 1};
        System.arraycopy(v, 0, o, 0, 16);
    }

    // --- Satu gambar ---

    /** Kamera sedikit ke kiri mobil; saat naik tepat di atas jalan supaya atap di tepi jalan tidak menutupinya. */
    static float side(float rise) {
        return 2.2f * (1 - rise);
    }

    /** Jarak dan tinggi kamera di belakang mobil; rise 1 = sedikit lebih tinggi dan dekat, tapi jalan di depan tetap terlihat. */
    static float back(float rise) {
        return 28 - 7 * rise;
    }

    static float height(float rise) {
        return 13.4f + 7 * rise;
    }

    void draw(Frame f, int w, int h) {
        boolean flat = f.flat && f.gps, sky = f.gps && !flat;
        float[] fog = sky ? (f.night ? new float[] {.2f, .165f, .17f} : new float[] {.70f, .69f, .68f})
                : f.night ? new float[] {.082f, .086f, .095f} : new float[] {.62f, .635f, .655f};
        GLES30.glViewport(0, 0, w, h);
        GLES30.glClearColor(fog[0], fog[1], fog[2], 1);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        GLES30.glUseProgram(program);
        float head = f.gps ? f.heading : 0, fx = (float) Math.sin(head), fz = (float) -Math.cos(head), sx = -fz, sz = fx;
        float px = f.gps ? f.x : 0, pz = f.gps ? f.z : 0, as = w / (float) h, ex, ey, ez;
        for (int i = 0; i < 16; i++) tmp[i] = 0;
        if (flat) {
            tmp[0] = 1 / f.span;
            tmp[5] = as / f.span;
            tmp[10] = -2 / 590f;
            tmp[14] = -610 / 590f;
            tmp[15] = 1;
            ex = px;
            ey = 300;
            ez = pz;
            look(view, ex, ey, ez, px, 0, pz, fx, 0, fz);
        } else {
            float k = 1 / (float) Math.tan(f.gps ? .36 : .33), near = f.gps ? 6 : .5f, far = f.gps ? 420 : 60;
            tmp[0] = k / as;
            tmp[5] = k;
            tmp[10] = -(far + near) / (far - near);
            tmp[11] = -1;
            tmp[14] = -2 * far * near / (far - near);
            if (f.gps) {
                float back = back(f.rise), side = side(f.rise), to = 16;
                ex = px - fx * back - sx * side;
                ey = height(f.rise);
                ez = pz - fz * back - sz * side;
                look(view, ex, ey, ez, px + fx * to - sx * side, 0, pz + fz * to - sz * side, 0, 1, 0);
            } else {
                ex = 0;
                ey = 2.7f;
                ez = 7.2f;
                look(view, ex, ey, ez, 0, .62f, 0, 0, 1, 0);
            }
        }
        multiply(vp, tmp, view);
        GLES30.glUniformMatrix4fv(u[VP], 1, false, vp, 0);
        GLES30.glUniform3f(u[MT], ex, ey, ez);
        GLES30.glUniform3f(u[KB], fog[0], fog[1], fog[2]);
        GLES30.glUniform1f(u[ML], f.night ? 1 : 0);
        GLES30.glUniform1f(u[DT], flat ? 1 : 0);
        if (f.night) GLES30.glUniform3f(u[LZ], .035f, .045f, .085f);
        else GLES30.glUniform3f(u[LZ], .36f, .45f, .56f);
        GLES30.glUniform1f(u[LG], 0);
        GLES30.glUniform1f(u[JK], f.gps ? 260 : 32);
        GLES30.glUniform3f(u[MB], px, 0, pz);
        GLES30.glUniform2f(u[OF], f.offX, f.offZ);
        GLES30.glUniform3f(u[AR], fx, 0, fz);
        shine = 0;
        GLES30.glUniform3fv(u[WN], 9, f.night ? NIGHT : DAY, 0);
        if (sky) {
            GLES30.glDepthMask(false);
            GLES30.glUniform1f(u[LG], 1);
            draw(cube.vao, cube.n, ex, -200, ez, 600, 600, 600, PLATE, 0, false);
            GLES30.glUniform1f(u[LG], 0);
            GLES30.glDepthMask(true);
            draw(cube.vao, cube.n, ex, -1.05f, ez, 1600, 1, 1600,
                    f.night ? new float[] {.105f, .11f, .12f} : new float[] {.6f, .605f, .61f}, 0, false);
        }
        if (f.gps) {
            draw(cityVao, flat ? cityFlat : cityTotal, 0, 0, 0, .1f, .1f, .1f, PLATE, 0, true);
            if (flat) {
                if (f.route != null) route(f);
                return;
            }
        } else {
            draw(cube.vao, cube.n, 0, -1, 0, 90, 1, 90, f.night ? new float[] {.115f, .12f, .13f} : new float[] {.56f, .572f, .59f}, 0, false);
        }
        car(px, pz, f.gps ? -head : f.time * .5f, f.gps ? 2.3f : 1, f.gps ? .3f : 0, f.night);
    }

    /** Honda Jazz RS kuning; bentuknya di {@link CarMesh}. */
    private void car(float x, float z, float rot, float size, float lift, boolean night) {
        float co = (float) Math.cos(rot), si = (float) Math.sin(rot);
        float[] paint = night ? new float[] {.77f, .75f, .17f} : new float[] {.83f, .81f, .2f};
        float[] tail = night ? new float[] {1.5f, .1f, .09f} : new float[] {.74f, .06f, .07f};
        float[][] c = {paint, GLASS, BLACK, tail, CHROME, night ? LAMP : LENS, PLATE};
        GLES30.glUniform1f(u[HS], 1);
        for (int m = 0; m < body.length; m++) {
            if (body[m] == null) continue;
            shine = m == CarMesh.PAINT || m == CarMesh.GLASS || m == CarMesh.CHROME || m == CarMesh.TAIL && !night ? 1 : 0;
            draw(body[m].vao, body[m].n, x, lift, z, size, size, size, c[m], rot, false);
        }
        shine = 0;
        for (int s = -1; s <= 1; s += 2) {
            for (float k : new float[] {-1.265f, 1.265f}) {
                float a = s * .735f, px = (a * co + k * si) * size + x, pz = (-a * si + k * co) * size + z;
                for (int m = 0; m < wheel.length; m++) {
                    if (wheel[m] != null) draw(wheel[m].vao, wheel[m].n, px, .305f * size + lift, pz, s * size, size, size,
                            m == CarMesh.BLACK ? TIRE : m == CarMesh.PAINT ? HUB : RIM, rot, false);
                }
            }
        }
        GLES30.glUniform1f(u[HS], 0);
    }

    /** Jalur biru dengan tepi, tebalnya tetap di layar berapa pun skalanya; setelah belokan memudar ke warna jalan. */
    private void route(Frame f) {
        float mp = f.span / 296, w = 6.5f * mp;
        float[] r = f.route;
        float[] blue = f.night ? new float[] {.36f, .66f, .98f} : new float[] {.08f, .36f, .78f};
        float[] road = f.night ? new float[] {.36f, .37f, .39f} : new float[] {.87f, .875f, .885f};
        float len = length(r), solid = Math.min(len, f.turn + 6);
        line(slice(r, 0, solid), w + 2.2f * mp, 1f, f.night ? new float[] {.1f, .2f, .34f} : new float[] {.9f, .93f, .97f});
        line(slice(r, 0, solid), w, 1.2f, blue);
        int parts = 7;
        for (int i = 0; i < parts && len > solid + 1; i++) {
            float a = solid + (len - solid) * i / parts, b = solid + (len - solid) * (i + 1) / parts, k = (i + 1) / (parts + 1f);
            line(slice(r, a, b), w, 1.1f, new float[] {blue[0] + (road[0] - blue[0]) * k, blue[1] + (road[1] - blue[1]) * k, blue[2] + (road[2] - blue[2]) * k});
        }
    }

    private void line(float[] p, float half, float y, float[] c) {
        float[] v = ribbon(p, half, y);
        if (v.length == 0) return;
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, lineVbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, v.length * 4, buffer(v), GLES30.GL_DYNAMIC_DRAW);
        draw(lineVao, v.length / 3, 0, 0, 0, 1, 1, 1, c, 0, false);
    }

    static float length(float[] p) {
        float s = 0;
        for (int i = 2; i + 1 < p.length; i += 2) s += (float) Math.hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1]);
        return s;
    }

    /** Potongan jalur dari jarak a sampai b, meter. */
    static float[] slice(float[] p, float a, float b) {
        float[] o = new float[p.length + 4];
        int n = 0;
        float s = 0;
        for (int i = 2; i + 1 < p.length; i += 2) {
            float dx = p[i] - p[i - 2], dz = p[i + 1] - p[i - 1], l = (float) Math.hypot(dx, dz);
            if (l == 0) continue;
            float t0 = Math.max(0, (a - s) / l), t1 = Math.min(1, (b - s) / l);
            if (t0 < t1) {
                if (n == 0) {
                    o[n++] = p[i - 2] + dx * t0;
                    o[n++] = p[i - 1] + dz * t0;
                }
                o[n++] = p[i - 2] + dx * t1;
                o[n++] = p[i - 1] + dz * t1;
            }
            s += l;
        }
        return java.util.Arrays.copyOf(o, n);
    }

    /** Pita selebar 2×half di sepanjang jalur, disambung di tikungan. */
    static float[] ribbon(float[] p, float half, float y) {
        int m = p.length / 2;
        if (m < 2) return new float[0];
        float[] o = new float[(m - 1) * 18];
        int k = 0;
        float lx = 0, lz = 0, rx = 0, rz = 0;
        for (int i = 0; i < m; i++) {
            int a = Math.max(0, i - 1), b = Math.min(m - 1, i + 1);
            float d1x = p[i * 2] - p[a * 2], d1z = p[i * 2 + 1] - p[a * 2 + 1], d2x = p[b * 2] - p[i * 2], d2z = p[b * 2 + 1] - p[i * 2 + 1];
            float l1 = Math.max(1e-4f, (float) Math.hypot(d1x, d1z)), l2 = Math.max(1e-4f, (float) Math.hypot(d2x, d2z));
            float dx = d1x / l1 + d2x / l2, dz = d1z / l1 + d2z / l2, l = (float) Math.hypot(dx, dz);
            if (l < 1e-3f) {
                dx = d1x / l1;
                dz = d1z / l1;
                l = 1;
            }
            // Di ujung hanya satu arah (l≈1); di tikungan dilebarkan supaya tebalnya tetap, paling banyak dua kali.
            float w = i == 0 || i == m - 1 ? half : Math.min(half * 2, half * 2 / l);
            float nx = -dz / l * w, nz = dx / l * w;
            float ax = p[i * 2] + nx, az = p[i * 2 + 1] + nz, bx = p[i * 2] - nx, bz = p[i * 2 + 1] - nz;
            if (i > 0) {
                for (float f : new float[] {lx, y, lz, rx, y, rz, ax, y, az, rx, y, rz, bx, y, bz, ax, y, az}) o[k++] = f;
            }
            lx = ax;
            lz = az;
            rx = bx;
            rz = bz;
        }
        return o;
    }
}
