// Host tests for the XR core, runnable without a headset:
//   1. maths: placement, ray picking, grabs
//   2. snapshot parsing: a good snapshot, and malformed ones that must be refused
//   3. Filament: the materials load and a sample system renders offscreen (GL, hidden window); the image is checked
//      for a lit planet and saved as ssxr_render.ppm
#include "gfx_context.h"
#include "solar_scene.h"
#include "world_snapshot.h"
#include "xr_math.h"

#include <filament/Camera.h>
#include <filament/Engine.h>
#include <filament/RenderTarget.h>
#include <filament/Renderer.h>
#include <filament/Texture.h>
#include <filament/View.h>
#include <filament/Viewport.h>
#include <backend/PixelBufferDescriptor.h>
#include <utils/EntityManager.h>

#include <cmath>
#include <cstdio>
#include <cstring>
#include <vector>

using namespace ssxr;

static int g_failed = 0, g_passed = 0;
#define CHECK(cond)                                                                       \
    do {                                                                                  \
        if (cond) {                                                                       \
            g_passed++;                                                                   \
        } else {                                                                          \
            g_failed++;                                                                   \
            std::printf("FAIL %s:%d  %s\n", __FILE__, __LINE__, #cond);                   \
        }                                                                                 \
    } while (0)
static bool near(double a, double b, double eps = 1e-4) { return std::fabs(a - b) <= eps; }

// ---------------------------------------------------------------------------------------------------------------

static void testMath() {
    SystemPlacement p;
    p.pose.position = {0, 1, -0.5f};
    p.size = 0.6f;
    // the snapshot centre maps to the placement origin; +x to +X, +y to +Z
    Vec3 c = p.gameToRoom(100, 200, 0, 100, 200, 1000);
    CHECK(near(c.x, 0) && near(c.y, 1) && near(c.z, -0.5f));
    Vec3 e = p.gameToRoom(600, 200, 0, 100, 200, 1000);
    CHECK(near(e.x, 0.3f) && near(e.z, -0.5f));
    // a ray straight down onto that point comes back to the game point
    double gx, gy;
    CHECK(p.rayToGame({0.3f, 2, -0.5f}, {0, -1, 0}, 100, 200, 1000, gx, gy));
    CHECK(near(gx, 600, 1e-2) && near(gy, 200, 1e-2));
    // parallel rays and rays pointing away miss
    CHECK(!p.rayToGame({0, 2, 0}, {1, 0, 0}, 0, 0, 1000, gx, gy));
    CHECK(!p.rayToGame({0, 2, 0}, {0, 1, 0}, 0, 0, 1000, gx, gy));
    // turned placements still round-trip
    SystemPlacement t = p;
    t.pose.orientation = Quat::axisAngle({0, 1, 0}, 0.7f);
    Vec3 w = t.gameToRoom(-250, 340, 0, 0, 0, 1000);
    Vec3 from = w + Vec3{0.1f, 0.5f, 0.05f};
    CHECK(t.rayToGame(from, normalize(w - from), 0, 0, 1000, gx, gy));
    CHECK(near(gx, -250, 0.05) && near(gy, 340, 0.05));

    // HUD quad: the centre is u = v = 0.5, top-left corner is 0,0
    Pose quad{{0, 1.5f, -1}, {}};
    float u, v, d;
    CHECK(rayHitsQuad(quad, 0.8f, 0.4f, {0, 1.5f, 0}, {0, 0, -1}, u, v, d));
    CHECK(near(u, 0.5f) && near(v, 0.5f) && near(d, 1));
    CHECK(rayHitsQuad(quad, 0.8f, 0.4f, {-0.39f, 1.69f, 0}, {0, 0, -1}, u, v, d));
    CHECK(u < 0.05f && v < 0.05f);
    CHECK(!rayHitsQuad(quad, 0.8f, 0.4f, {0, 1.5f, -2}, {0, 0, 1}, u, v, d)); // from behind
    CHECK(!rayHitsQuad(quad, 0.8f, 0.4f, {1, 1.5f, 0}, {0, 0, -1}, u, v, d)); // beside it

    // two-hand grab: hands spread twice as far -> twice the size, clamped
    SystemPlacement g;
    g.size = 1.0f;
    SystemPlacement g2 = twoHandGrab(g, {-0.1f, 1, 0}, {0.1f, 1, 0}, {-0.2f, 1, 0}, {0.2f, 1, 0}, 0.35f, 6);
    CHECK(near(g2.size, 2.0f));
    SystemPlacement g3 = twoHandGrab(g, {-0.1f, 1, 0}, {0.1f, 1, 0}, {-5, 1, 0}, {5, 1, 0}, 0.35f, 6);
    CHECK(near(g3.size, 6.0f));
    // hands turning a quarter turn turn the system the same way
    SystemPlacement g4 = twoHandGrab(g, {-0.1f, 1, 0}, {0.1f, 1, 0}, {0, 1, 0.1f}, {0, 1, -0.1f}, 0.35f, 6);
    Vec3 x = g4.pose.orientation.rotate({1, 0, 0});
    CHECK(near(x.x, 0, 1e-3) && near(std::fabs(x.z), 1, 1e-3));
    // one hand: the system moves with it
    SystemPlacement o = oneHandGrab(p, Pose{{0, 1, 0}, {}}, Pose{{0.2f, 1.1f, 0}, {}});
    CHECK(near(o.pose.position.x, 0.2f) && near(o.pose.position.y, 1.1f) && near(o.pose.position.z, -0.5f));

    // the table spot is in front of the head at table height
    Pose head{{0, 1.6f, 0}, Quat::axisAngle({0, 1, 0}, 1.5707963f)}; // facing -X
    SystemPlacement tp = tablePlacement(head, 0, 0.85f, 0.65f, 0.6f);
    CHECK(near(tp.pose.position.x, -0.65f, 1e-3) && near(tp.pose.position.z, 0, 1e-3) && near(tp.pose.position.y, 1.03f, 1e-3));
}

// ---------------------------------------------------------------------------------------------------------------

struct Builder {
    std::vector<uint8_t> b;
    template <typename T>
    void put(const T& v) {
        const uint8_t* p = reinterpret_cast<const uint8_t*>(&v);
        b.insert(b.end(), p, p + sizeof v);
    }
};

static std::vector<uint8_t> sampleSnapshot(bool galaxy = false) {
    Builder s;
    SnapshotHeader h{};
    h.magic = SNAPSHOT_MAGIC;
    h.version = SNAPSHOT_VERSION;
    h.frameKind = galaxy ? FRAME_GALAXY : FRAME_SYSTEM;
    h.bodyCount = 4;
    h.pathCount = 2;
    h.pathPointCount = 64 + 3;
    h.mainStarId = 1;
    h.centerX = 0;
    h.centerY = 0;
    h.extent = 1000;
    h.simTime = 12.5;
    s.put(h);
    auto body = [&](int id, uint32_t kind, uint32_t color, uint32_t flags, double x, double y, float r) {
        BodySnap b{};
        b.id = id;
        b.kind = kind;
        b.color = color;
        b.flags = flags;
        b.x = x;
        b.y = y;
        b.radius = r;
        b.spin = 0.4f;
        b.tilt = 23;
        b.atmosphereColor = 0x88BBFF;
        b.ringColor = 0xC0D8C090;
        b.glow = 1;
        s.put(b);
    };
    body(1, BODY_STAR, 0xFFFFE090, 0, 0, 0, 40);
    body(2, BODY_PLANET, 0xFF3A7AD0, BODY_ATMOSPHERE | BODY_SELECTED, 260, 0, 55);
    body(3, BODY_PLANET, 0xFFD0A060, BODY_RINGS, -150, 300, 35);
    body(4, BODY_CRAFT, 0xFFE0E0E0, BODY_AIMED, 120, -200, 4);
    PathSnap orbit{0x8060A0FFu, 64, PATH_ORBIT, 0};
    s.put(orbit);
    for (int i = 0; i < 64; i++) {
        float a = float(i) / 63 * 6.2831853f;
        s.put(260 * std::cos(a));
        s.put(260 * std::sin(a));
    }
    PathSnap pred{0xFFFFD040u, 3, PATH_PREDICTION, 0};
    s.put(pred);
    for (float v : {120.f, -200.f, 160.f, -120.f, 230.f, -10.f}) s.put(v);
    return s.b;
}

static void testSnapshot() {
    std::vector<uint8_t> good = sampleSnapshot();
    WorldSnapshot w;
    CHECK(w.parse(good.data(), good.size()));
    CHECK(w.bodies.size() == 4 && w.paths.size() == 2 && w.points.size() == size_t(67) * 2);
    CHECK(w.paths[1].first == 64 && w.paths[1].info.style == PATH_PREDICTION);
    CHECK(w.bodies[1].id == 2 && (w.bodies[1].flags & BODY_SELECTED));

    // truncated, wrong magic, lying counts: refused, and the old snapshot is kept
    CHECK(!w.parse(good.data(), good.size() - 3));
    std::vector<uint8_t> bad = good;
    bad[0] ^= 0xFF;
    CHECK(!w.parse(bad.data(), bad.size()));
    bad = good;
    reinterpret_cast<SnapshotHeader*>(bad.data())->bodyCount = 1000000;
    CHECK(!w.parse(bad.data(), bad.size()));
    bad = good;
    reinterpret_cast<PathSnap*>(bad.data() + sizeof(SnapshotHeader) + 4 * sizeof(BodySnap))->pointCount = 0x7FFFFFFF;
    CHECK(!w.parse(bad.data(), bad.size()));
    CHECK(w.bodies.size() == 4);
    // non-finite bodies are dropped, the rest kept
    bad = good;
    reinterpret_cast<BodySnap*>(bad.data() + sizeof(SnapshotHeader))[2].x = std::nan("");
    CHECK(w.parse(bad.data(), bad.size()));
    CHECK(w.bodies.size() == 3);

    // the exchange hands over the newest
    SnapshotExchange ex;
    CHECK(ex.acquire().bodies.empty());
    CHECK(ex.submit(good.data(), good.size()));
    const WorldSnapshot& a = ex.acquire();
    CHECK(a.bodies.size() == 4);
    uint64_t serial = a.serial;
    CHECK(ex.acquire().serial == serial); // nothing new: same one
    CHECK(!ex.submit(bad.data(), 10));
    CHECK(ex.acquire().serial == serial);
}

// ---------------------------------------------------------------------------------------------------------------

static void testRender() {
    using namespace filament;
    GfxContext gfx;
    if (!gfx.create()) {
        std::printf("SKIP render: no OpenGL 4.1 context on this machine\n");
        return;
    }
    gfx.release();
    Engine* engine = Engine::Builder().backend(Engine::Backend::OPENGL).sharedContext(gfx.sharedContext()).build();
    CHECK(engine != nullptr);
    if (!engine) return;
    gfx.makeCurrent();
    {
        SolarScene scene;
        SceneOptions so;
        CHECK(scene.init(engine, so));

        std::vector<uint8_t> bytes = sampleSnapshot();
        WorldSnapshot snap;
        CHECK(snap.parse(bytes.data(), bytes.size()));
        // a baked texture for planet 2: blue ocean, green band
        TextureUpload t;
        t.bodyId = 2;
        t.version = 1;
        t.width = 64;
        t.height = 32;
        t.albedo.resize(64 * 32 * 4);
        for (uint32_t y = 0; y < 32; y++)
            for (uint32_t x = 0; x < 64; x++) {
                uint8_t* p = &t.albedo[(y * 64 + x) * 4];
                bool land = (y > 12 && y < 20) || ((x / 8 + y / 8) % 3 == 0);
                p[0] = land ? 60 : 20;
                p[1] = land ? 140 : 70;
                p[2] = land ? 50 : 170;
                p[3] = 255;
            }
        scene.queueTexture(std::move(t));

        SystemPlacement placement;
        placement.pose.position = {0, 1.03f, -0.65f};
        placement.size = 0.6f;
        Pose anchor{{0, 0, -0.65f}, {}};
        scene.setTableAnchor(anchor);
        scene.update(snap, placement, 1.0);
        scene.update(snap, placement, 1.1); // the second frame applies the waiting texture
        CHECK(scene.bodyNodeCount() == 4);

        const uint32_t W = 480, H = 360;
        Texture* color = Texture::Builder().width(W).height(H).levels(1).format(Texture::InternalFormat::RGBA8)
                                 .usage(Texture::Usage::COLOR_ATTACHMENT | Texture::Usage::SAMPLEABLE | Texture::Usage::BLIT_SRC).build(*engine);
        Texture* depth = Texture::Builder().width(W).height(H).levels(1).format(Texture::InternalFormat::DEPTH24)
                                 .usage(Texture::Usage::DEPTH_ATTACHMENT).build(*engine);
        RenderTarget* rt = RenderTarget::Builder().texture(RenderTarget::AttachmentPoint::COLOR, color)
                                   .texture(RenderTarget::AttachmentPoint::DEPTH, depth).build(*engine);
        utils::Entity camE = utils::EntityManager::get().create();
        Camera* cam = engine->createCamera(camE);
        cam->setExposure(1.0f);
        cam->setProjection(55.0, double(W) / H, 0.03, 120.0);
        cam->lookAt({0, 1.45f, 0.05f}, {0, 1.03f, -0.65f}, {0, 1, 0});
        View* view = engine->createView();
        view->setScene(scene.scene());
        view->setCamera(cam);
        view->setViewport({0, 0, W, H});
        view->setRenderTarget(rt);
        view->setShadowingEnabled(false);
        Renderer* renderer = engine->createRenderer();
        Renderer::ClearOptions co;
        co.clear = true;
        co.clearColor = {0, 0, 0, 1};
        renderer->setClearOptions(co);
        SwapChain* sc = engine->createSwapChain(16, 16, 0);

        std::vector<uint8_t> pixels(size_t(W) * H * 4);
        bool readDone = false;
        for (int frame = 0; frame < 3; frame++) {
            scene.update(snap, placement, 1.2 + frame * 0.016);
            if (renderer->beginFrame(sc)) {
                renderer->render(view);
                if (frame == 2) {
                    renderer->readPixels(rt, 0, 0, W, H,
                                         backend::PixelBufferDescriptor(pixels.data(), pixels.size(), backend::PixelDataFormat::RGBA,
                                                                        backend::PixelDataType::UBYTE,
                                                                        [](void*, size_t, void* u) { *static_cast<bool*>(u) = true; }, &readDone));
                }
                renderer->endFrame();
            }
            engine->flushAndWait();
        }
        engine->flushAndWait();
        CHECK(readDone);
        // something was drawn: count bright and coloured pixels
        size_t lit = 0, blue = 0, warm = 0;
        for (size_t i = 0; i < size_t(W) * H; i++) {
            const uint8_t* p = &pixels[i * 4];
            if (p[0] + p[1] + p[2] > 60) lit++;
            if (p[2] > p[0] + 25 && p[2] > 50) blue++;
            if (p[0] > 200 && p[1] > 150) warm++;
        }
        std::printf("render: %zu lit, %zu blue, %zu warm of %u pixels\n", lit, blue, warm, W * H);
        CHECK(lit > 2000);   // stars, the table rim, the planets
        CHECK(blue > 50);    // the textured ocean planet, orbit
        CHECK(warm > 30);    // the star
        if (FILE* f = std::fopen("ssxr_render.ppm", "wb")) {
            std::fprintf(f, "P6\n%u %u\n255\n", W, H);
            for (uint32_t y = 0; y < H; y++) // Filament's readPixels hands rows over top first
                for (uint32_t x = 0; x < W; x++) std::fwrite(&pixels[(size_t(y) * W + x) * 4], 1, 3, f);
            std::fclose(f);
        }

        engine->destroy(sc);
        engine->destroy(renderer);
        engine->destroy(view);
        engine->destroyCameraComponent(camE);
        utils::EntityManager::get().destroy(camE);
        engine->destroy(rt);
        engine->destroy(color);
        engine->destroy(depth);
        scene.destroy();
    }
    Engine::destroy(&engine);
    gfx.destroy();
}

int main() {
    testMath();
    testSnapshot();
    testRender();
    std::printf("%d passed, %d failed\n", g_passed, g_failed);
    return g_failed ? 1 : 0;
}
