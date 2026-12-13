#include "solar_scene.h"
#include "log.h"
#include "solarsim_xr.h"
#include "ssxr_materials.h" // generated: the compiled .filamat files

#include <filament/IndexBuffer.h>
#include <filament/LightManager.h>
#include <filament/RenderableManager.h>
#include <filament/TextureSampler.h>
#include <filament/TransformManager.h>
#include <filament/VertexBuffer.h>
#include <gltfio/AssetLoader.h>
#include <gltfio/FilamentAsset.h>
#include <gltfio/MaterialProvider.h>
#include <gltfio/ResourceLoader.h>
#include <gltfio/TextureProvider.h>
#include <gltfio/materials/uberarchive.h>
#include <math/mat4.h>
#include <math/vec3.h>
#include <math/vec4.h>
#include <utils/EntityManager.h>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>
#include <iterator>

using namespace filament;
using namespace filament::math;
using utils::Entity;
using utils::EntityManager;

namespace ssxr {

namespace {

constexpr float PI = 3.14159265358979f;
// the table's projector ring: a soft glow (it sits half a metre away, low in view, so bloom blows anything brighter out)
constexpr float RIM_GLOW = 0.7f;
constexpr int HAND_JOINTS = 26; // XR_HAND_JOINT_COUNT_EXT

float4 argbToLinear(uint32_t argb, float alpha = -1) {
    auto lin = [](float c) { return c <= 0.04045f ? c / 12.92f : std::pow((c + 0.055f) / 1.055f, 2.4f); };
    float r = ((argb >> 16) & 255) / 255.0f, g = ((argb >> 8) & 255) / 255.0f, b = (argb & 255) / 255.0f;
    float a = alpha >= 0 ? alpha : (argb >> 24) / 255.0f;
    return {lin(r), lin(g), lin(b), a};
}

Material* loadMaterial(Engine* e, const unsigned char* data, size_t size, const char* name) {
    Material* m = Material::Builder().package(data, size).build(*e);
    if (!m) SSXR_LOGE("material %s failed to load", name);
    return m;
}

Texture* solidTexture(Engine* e, uint32_t rgba) {
    Texture* t = Texture::Builder().width(1).height(1).levels(1).format(Texture::InternalFormat::SRGB8_A8).build(*e);
    auto* px = static_cast<uint8_t*>(std::malloc(4));
    px[0] = rgba >> 24;
    px[1] = (rgba >> 16) & 255;
    px[2] = (rgba >> 8) & 255;
    px[3] = rgba & 255;
    t->setImage(*e, 0, Texture::PixelBufferDescriptor(px, 4, Texture::Format::RGBA, Texture::Type::UBYTE,
                                                      [](void* b, size_t, void*) { std::free(b); }));
    return t;
}

TextureSampler globeSampler() {
    TextureSampler s(TextureSampler::MinFilter::LINEAR_MIPMAP_LINEAR, TextureSampler::MagFilter::LINEAR);
    s.setWrapModeS(TextureSampler::WrapMode::REPEAT);
    s.setWrapModeT(TextureSampler::WrapMode::CLAMP_TO_EDGE);
    s.setAnisotropy(4.0f);
    return s;
}

mat4f toMat(const Pose& p, float scale) {
    float m[16];
    poseToMatrix(p, scale, m);
    mat4f out;
    std::memcpy(&out, m, sizeof m);
    return out;
}

} // namespace

bool SolarScene::init(Engine* engine, const SceneOptions& options) {
    engine_ = engine;
    options_ = options;
    scene_ = engine->createScene();
    matPlanet_ = loadMaterial(engine, mat::planet, mat::planet_size, "planet");
    matLit_ = loadMaterial(engine, mat::lit_color, mat::lit_color_size, "lit_color");
    matGlow_ = loadMaterial(engine, mat::glow, mat::glow_size, "glow");
    matRing_ = loadMaterial(engine, mat::ring, mat::ring_size, "ring");
    matVertex_ = loadMaterial(engine, mat::vertex_color, mat::vertex_color_size, "vertex_color");
    matStar_ = loadMaterial(engine, mat::star, mat::star_size, "star");
    if (!matPlanet_ || !matLit_ || !matGlow_ || !matRing_ || !matVertex_ || !matStar_) return false;
    white_ = solidTexture(engine, 0xFFFFFFFFu);
    black_ = solidTexture(engine, 0x000000FFu);

    const bool lo = options.lowQuality;
    sphere_ = makeSphere(*engine, lo ? 40 : 64, lo ? 20 : 32);
    sphereLow_ = makeSphere(*engine, 12, 6);
    cone_ = makeCone(*engine, 0.5f, 1.6f, 10);
    planetRing_ = makeAnnulus(*engine, 1.3f, 2.3f, 96);
    disc_ = makeAnnulus(*engine, 1.4f, 4.2f, 96);
    marker_ = makeAnnulus(*engine, 1.35f, 1.55f, 64);

    // the main star's light
    sun_ = EntityManager::get().create();
    LightManager::Builder(LightManager::Type::POINT).color({1, 0.96f, 0.9f}).intensity(10.0f).falloff(10.0f).build(*engine, sun_);
    scene_->addEntity(sun_);

    // trails and paths: one batch, rebuilt every frame
    ribbonMi_ = matVertex_->createInstance();
    ribbonMi_->setParameter("intensity", 1.6f);

    buildObservatory();
    if (options.tableModelPath.empty() || !loadTableModel(options.tableModelPath)) buildProceduralTable();
    placeTable();
    return true;
}

void SolarScene::destroy() {
    if (!engine_) return;
    Engine& e = *engine_;
    for (auto& kv : nodes_) destroyNode(kv.second);
    nodes_.clear();
    auto kill = [&](Entity ent) {
        if (!ent) return;
        scene_->remove(ent);
        e.destroy(ent);
        EntityManager::get().destroy(ent);
    };
    kill(sun_);
    kill(ribbonEntity_);
    for (Entity j : jointEntities_) kill(j);
    jointEntities_.clear();
    for (Entity& c : cursors_) {
        kill(c);
        c = {};
    }
    kill(pointerEntity_);
    pointerEntity_ = {};
    pointerBuilt_ = false;
    pointerRibbons_.destroy(e);
    for (MaterialInstance* mi : {jointMi_, cursorMi_[0], cursorMi_[1], pointerMi_}) if (mi) e.destroy(mi);
    jointMi_ = pointerMi_ = cursorMi_[0] = cursorMi_[1] = nullptr;
    kill(sky_);
    for (Entity t : tableParts_) kill(t);
    tableParts_.clear();
    if (tableAsset_) {
        scene_->removeEntities(tableAsset_->getEntities(), tableAsset_->getEntityCount());
        gltfLoader_->destroyAsset(tableAsset_);
        tableAsset_ = nullptr;
    }
    delete gltfResources_;
    gltfResources_ = nullptr;
    delete gltfTextures_;
    gltfTextures_ = nullptr;
    if (gltfLoader_) {
        gltfio::AssetLoader::destroy(&gltfLoader_);
    }
    if (gltfMaterials_) {
        gltfMaterials_->destroyMaterials();
        delete gltfMaterials_;
        gltfMaterials_ = nullptr;
    }
    for (MaterialInstance* mi : tableMis_) e.destroy(mi);
    tableMis_.clear();
    if (skyMi_) e.destroy(skyMi_);
    if (ribbonMi_) e.destroy(ribbonMi_);
    if (beamEntity_) {
        scene_->remove(beamEntity_);
        e.destroy(beamEntity_);
        EntityManager::get().destroy(beamEntity_);
        beamEntity_ = {};
    }
    if (beamMi_) e.destroy(beamMi_);
    beamMi_ = nullptr;
    beam_.destroy(e);
    skyMi_ = ribbonMi_ = rimMi_ = nullptr;
    ribbons_.destroy(e);
    for (Mesh* m : {&sphere_, &sphereLow_, &cone_, &planetRing_, &disc_, &marker_, &pedestal_, &dish_, &tableRim_, &starfield_}) m->destroy(e);
    if (white_) e.destroy(white_);
    if (black_) e.destroy(black_);
    for (Material* m : {matPlanet_, matLit_, matGlow_, matRing_, matVertex_, matStar_}) if (m) e.destroy(m);
    matPlanet_ = matLit_ = matGlow_ = matRing_ = matVertex_ = matStar_ = nullptr;
    e.destroy(scene_);
    scene_ = nullptr;
    engine_ = nullptr;
}

void SolarScene::queueTexture(TextureUpload&& t) {
    std::lock_guard<std::mutex> g(uploadLock_);
    // a newer bake for the same body replaces one still waiting
    for (auto& u : uploads_) {
        if (u.bodyId == t.bodyId) {
            u = std::move(t);
            return;
        }
    }
    uploads_.push_back(std::move(t));
}

void SolarScene::setPassthrough(bool on) {
    if (on == passthrough_) return;
    passthrough_ = on;
    auto& rm = engine_->getRenderableManager();
    auto show = [&](Entity e) {
        if (!e) return;
        if (on) scene_->remove(e);
        else scene_->addEntity(e);
        (void) rm;
    };
    show(sky_);
    for (Entity t : tableParts_) show(t);
    if (tableAsset_) {
        if (on) scene_->removeEntities(tableAsset_->getEntities(), tableAsset_->getEntityCount());
        else scene_->addEntities(tableAsset_->getEntities(), tableAsset_->getEntityCount());
    }
}

void SolarScene::setTableAnchor(const Pose& floorPose) {
    tableAnchor_ = floorPose;
    placeTable();
}

void SolarScene::buildHands() {
    jointMi_ = matGlow_->createInstance();
    jointMi_->setParameter("color", float4{0.45f, 0.8f, 1.0f, 1});
    jointMi_->setParameter("intensity", 0.55f);
    for (int k = 0; k < 2; k++) {
        cursorMi_[k] = matGlow_->createInstance();
        cursorMi_[k]->setParameter("color", float4{0.7f, 0.92f, 1.0f, 1});
        cursorMi_[k]->setParameter("intensity", 1.5f);
    }
    pointerMi_ = matVertex_->createInstance();
    pointerMi_->setParameter("intensity", 1.0f);
    auto& rm = engine_->getRenderableManager();
    for (int i = 0; i < 2 * HAND_JOINTS; i++) {
        Entity e = makeRenderable(sphereLow_, jointMi_, false, 4);
        rm.setLayerMask(rm.getInstance(e), 0xFF, 0);
        jointEntities_.push_back(e);
    }
    for (int k = 0; k < 2; k++) {
        cursors_[k] = makeRenderable(sphereLow_, cursorMi_[k], false, 4);
        rm.setLayerMask(rm.getInstance(cursors_[k]), 0xFF, 0);
    }
}

void SolarScene::setHands(const HandVisual hands[2], const Vec3& head) {
    if (jointEntities_.empty()) buildHands();
    auto& rm = engine_->getRenderableManager();
    pointerRibbons_.begin();
    for (int k = 0; k < 2; k++) {
        const HandVisual& h = hands[k];
        // joints: small glowing beads, the fingertips a touch brighter when pinching
        for (int j = 0; j < HAND_JOINTS; j++) {
            Entity e = jointEntities_[size_t(k * HAND_JOINTS + j)];
            const bool on = h.joints && h.radii && h.radii[j] > 0;
            rm.setLayerMask(rm.getInstance(e), 0xFF, on ? 0xFF : 0);
            if (!on) continue;
            Pose p;
            p.position = h.joints[j];
            setTransform(e, p, h.radii[j] * 0.75f); // the sphere mesh has radius 1
        }
        // the cursor where the ray lands
        const bool cur = h.ray && h.cursor;
        rm.setLayerMask(rm.getInstance(cursors_[k]), 0xFF, cur ? 0xFF : 0);
        if (cur) {
            Pose p;
            p.position = h.rayEnd;
            const float dist = length(h.rayEnd - head);
            setTransform(cursors_[k], p, (0.0035f + 0.0025f * h.press) * std::max(0.5f, dist)); // same size on screen
            cursorMi_[k]->setParameter("intensity", 1.2f + 2.0f * h.press);
        }
        if (!h.ray) continue;
        // the ray: a thin ribbon turned to face the eyes, fading out where it doesn't hit anything
        const Vec3 d = h.rayEnd - h.rayStart;
        const float len = length(d);
        if (len < 0.01f) continue;
        const Vec3 dir = d * (1.0f / len), mid = (h.rayStart + h.rayEnd) * 0.5f;
        Vec3 side = cross(dir, normalize(head - mid));
        Vec3 up = length(side) > 1e-4f ? normalize(cross(side, dir)) : Vec3{0, 1, 0};
        const float upv[3] = {up.x, up.y, up.z};
        const int n = 8;
        float xyz[n * 3];
        for (int i = 0; i < n; i++) { // from the hand out: a "trail" fades toward its last point
            Vec3 p = h.rayStart + d * (float(i) / float(n - 1));
            xyz[i * 3] = p.x;
            xyz[i * 3 + 1] = p.y;
            xyz[i * 3 + 2] = p.z;
        }
        const uint32_t a = uint32_t(90 + 120 * h.press);
        const uint32_t argb = (a << 24) | 0x8CD8FFu;
        pointerRibbons_.addStrip(xyz, n, 0.0022f, argb, upv, !h.cursor);
    }
    if (pointerRibbons_.upload(*engine_)) {
        if (!pointerBuilt_) {
            pointerEntity_ = EntityManager::get().create();
            RenderableManager::Builder(1)
                    .boundingBox(pointerRibbons_.bounds())
                    .geometry(0, RenderableManager::PrimitiveType::TRIANGLES, pointerRibbons_.vb(), pointerRibbons_.ib(), 0, pointerRibbons_.indexCount())
                    .material(0, pointerMi_)
                    .culling(false)
                    .castShadows(false)
                    .priority(7)
                    .build(*engine_, pointerEntity_);
            scene_->addEntity(pointerEntity_);
            pointerBuilt_ = true;
        } else {
            auto ri = rm.getInstance(pointerEntity_);
            rm.setGeometryAt(ri, 0, RenderableManager::PrimitiveType::TRIANGLES, pointerRibbons_.vb(), pointerRibbons_.ib(), 0, pointerRibbons_.indexCount());
            rm.setAxisAlignedBoundingBox(ri, pointerRibbons_.bounds());
            if (!scene_->hasEntity(pointerEntity_)) scene_->addEntity(pointerEntity_);
        }
    } else if (pointerBuilt_ && scene_->hasEntity(pointerEntity_)) {
        scene_->remove(pointerEntity_);
    }
}

void SolarScene::setHologram(bool visible, const Pose& panel, float width, float height) {
    auto& rm = engine_->getRenderableManager();
    // the beam rises from the table top (just inside the rim) to the panel's bottom edge
    const Vec3 bottomLocal{0, -height * 0.5f, 0};
    const Vec3 panelBottom = panel.transform(bottomLocal);
    const float rise = panelBottom.y - (TABLE_HEIGHT + 0.004f);
    if (!visible || rise < 0.02f || tableParts_.empty()) {
        if (beamEntity_) rm.setLayerMask(rm.getInstance(beamEntity_), 0xFF, 0);
        return;
    }
    const float w = width * 0.92f;
    if (!beamEntity_ || std::fabs(w - beamW_) > 1e-3f || std::fabs(rise - beamH_) > 1e-3f) {
        if (beamEntity_) {
            scene_->remove(beamEntity_);
            engine_->destroy(beamEntity_);
            EntityManager::get().destroy(beamEntity_);
            beamEntity_ = {};
            beam_.destroy(*engine_);
        }
        if (!beamMi_) {
            beamMi_ = matRing_->createInstance();
            beamMi_->setParameter("inner", float4{0.15f, 0.55f, 0.95f, 0.22f}); // at the table: brightest
            beamMi_->setParameter("color", float4{0.25f, 0.75f, 1.0f, 0.05f}); // at the panel: almost gone
            beamMi_->setParameter("bands", 0.0f);
            beamMi_->setParameter("intensity", 1.0f);
        }
        beam_ = makeBeam(*engine_, w * 0.55f, w, rise);
        beamEntity_ = makeRenderable(beam_, beamMi_, false, 6);
        beamW_ = w;
        beamH_ = rise;
    }
    rm.setLayerMask(rm.getInstance(beamEntity_), 0xFF, 0xFF);
    Pose p = panel;
    p.position = {panelBottom.x, TABLE_HEIGHT + 0.004f, panelBottom.z};
    // stand it upright, facing the same way as the panel (ignore the panel's tilt)
    Vec3 f = panel.orientation.rotate({0, 0, 1});
    f.y = 0;
    f = length(f) > 1e-4f ? normalize(f) : Vec3{0, 0, 1};
    p.orientation = Quat::axisAngle({0, 1, 0}, std::atan2(f.x, f.z));
    setTransform(beamEntity_, p, 1.0f);
}

Entity SolarScene::makeRenderable(const Mesh& mesh, MaterialInstance* mi, bool castShadows, uint8_t priority) {
    Entity e = EntityManager::get().create();
    RenderableManager::Builder(1)
            .boundingBox(mesh.bounds)
            .geometry(0, RenderableManager::PrimitiveType::TRIANGLES, mesh.vb, mesh.ib, 0, mesh.indexCount)
            .material(0, mi)
            .castShadows(castShadows)
            .receiveShadows(false)
            .priority(priority)
            .build(*engine_, e);
    engine_->getTransformManager().create(e);
    scene_->addEntity(e);
    return e;
}

void SolarScene::setTransform(Entity e, const Pose& pose, float scale) {
    auto& tm = engine_->getTransformManager();
    auto ti = tm.getInstance(e);
    if (ti) tm.setTransform(ti, toMat(pose, scale));
}

// ---------------------------------------------------------------------------------------------------------------
// the observatory: a starfield dome and the war table
// ---------------------------------------------------------------------------------------------------------------

void SolarScene::buildObservatory() {
    starfield_ = makeStarfield(*engine_, options_.lowQuality ? 2500 : 5000, 45.0f, 0x5eed5u);
    skyMi_ = matStar_->createInstance();
    skyMi_->setParameter("intensity", 1.0f);
    sky_ = makeRenderable(starfield_, skyMi_, false, 0);
    auto& rm = engine_->getRenderableManager();
    rm.setCulling(rm.getInstance(sky_), false);
}

void SolarScene::buildProceduralTable() {
    const float top = 0.85f; // TABLE_HEIGHT
    pedestal_ = makeCylinder(*engine_, 0.085f, top - 0.04f, 32);
    dish_ = makeCylinder(*engine_, 0.56f, 0.04f, 96);
    tableRim_ = makeAnnulus(*engine_, 0.49f, 0.555f, 128);

    MaterialInstance* metal = matLit_->createInstance();
    metal->setParameter("baseColor", float4{0.035f, 0.04f, 0.05f, 1});
    metal->setParameter("metallic", 0.9f);
    metal->setParameter("roughness", 0.35f);
    metal->setParameter("emissive", float4{0, 0, 0, 0});
    MaterialInstance* dishMi = matLit_->createInstance();
    dishMi->setParameter("baseColor", float4{0.02f, 0.025f, 0.035f, 1});
    dishMi->setParameter("metallic", 0.6f);
    dishMi->setParameter("roughness", 0.5f);
    dishMi->setParameter("emissive", float4{0.002f, 0.01f, 0.018f, 0});
    rimMi_ = matRing_->createInstance();
    rimMi_->setParameter("color", float4{0.22f, 0.68f, 0.9f, 0.8f});
    rimMi_->setParameter("inner", float4{0.08f, 0.35f, 0.8f, 0.3f});
    rimMi_->setParameter("bands", 0.0f);
    rimMi_->setParameter("intensity", RIM_GLOW);
    tableMis_ = {metal, dishMi, rimMi_};
    tableParts_.push_back(makeRenderable(pedestal_, metal, false));
    tableParts_.push_back(makeRenderable(dish_, dishMi, false));
    tableParts_.push_back(makeRenderable(tableRim_, rimMi_, false, 6));
}

bool SolarScene::loadTableModel(const std::string& path) {
    std::ifstream in(path, std::ios::binary);
    if (!in) {
        SSXR_LOGI("no table model at %s: using the procedural table", path.c_str());
        return false;
    }
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    gltfMaterials_ = gltfio::createUbershaderProvider(engine_, UBERARCHIVE_DEFAULT_DATA, UBERARCHIVE_DEFAULT_SIZE);
    gltfio::AssetConfiguration ac{};
    ac.engine = engine_;
    ac.materials = gltfMaterials_;
    gltfLoader_ = gltfio::AssetLoader::create(ac);
    tableAsset_ = gltfLoader_->createAsset(bytes.data(), uint32_t(bytes.size()));
    if (!tableAsset_) {
        SSXR_LOGW("%s is not a glTF binary the loader can read", path.c_str());
        return false;
    }
    gltfio::ResourceConfiguration rc{};
    rc.engine = engine_;
    rc.normalizeSkinningWeights = true;
    gltfResources_ = new gltfio::ResourceLoader(rc);
    gltfTextures_ = gltfio::createStbProvider(engine_);
    gltfResources_->addTextureProvider("image/png", gltfTextures_);
    gltfResources_->addTextureProvider("image/jpeg", gltfTextures_);
    if (!gltfResources_->loadResources(tableAsset_)) SSXR_LOGW("table model resources failed to load");
    tableAsset_->releaseSourceData();
    scene_->addEntities(tableAsset_->getEntities(), tableAsset_->getEntityCount());
    // fit it: about 1.15 m across, its top at table height
    Aabb box = tableAsset_->getBoundingBox();
    float3 ext = box.max - box.min;
    float across = std::max(ext.x, ext.z);
    tableModelScale_ = across > 1e-4f ? 1.15f / across : 1.0f;
    tableModelLift_ = -box.min.y * tableModelScale_;
    float h = ext.y * tableModelScale_;
    if (h > 1e-3f && std::fabs(h - 0.85f) > 0.25f) tableModelScale_ *= 0.85f / h, tableModelLift_ = -box.min.y * tableModelScale_;
    SSXR_LOGI("table model %s loaded (%zu entities)", path.c_str(), tableAsset_->getEntityCount());
    return true;
}

void SolarScene::placeTable() {
    if (tableAsset_) {
        Pose p = tableAnchor_;
        p.position = p.position + Vec3{0, tableModelLift_, 0};
        setTransform(tableAsset_->getRoot(), p, tableModelScale_);
    }
    if (tableParts_.size() >= 3) {
        setTransform(tableParts_[0], tableAnchor_, 1.0f);
        Pose dish = tableAnchor_;
        dish.position = tableAnchor_.transform({0, 0.85f - 0.04f, 0});
        setTransform(tableParts_[1], dish, 1.0f);
        Pose rim = tableAnchor_;
        rim.position = tableAnchor_.transform({0, 0.85f + 0.002f, 0});
        setTransform(tableParts_[2], rim, 1.0f);
    }
}

// ---------------------------------------------------------------------------------------------------------------
// bodies
// ---------------------------------------------------------------------------------------------------------------

SolarScene::Node& SolarScene::nodeFor(const BodySnap& b) {
    auto it = nodes_.find(b.id);
    if (it != nodes_.end() && it->second.kind == b.kind) return it->second;
    if (it != nodes_.end()) {
        destroyNode(it->second);
        nodes_.erase(it);
    }
    Node n;
    n.kind = b.kind;
    switch (b.kind) {
        case BODY_PLANET:
        case BODY_MOON: {
            n.mi = matPlanet_->createInstance();
            TextureSampler s = globeSampler();
            n.mi->setParameter("albedo", white_, s);
            n.mi->setParameter("emissive", black_, s);
            n.mi->setParameter("emissiveGain", 2.2f);
            n.body = makeRenderable(sphere_, n.mi, true);
            break;
        }
        case BODY_STAR:
        case BODY_GALAXY_STAR:
            n.mi = matGlow_->createInstance();
            n.body = makeRenderable(b.kind == BODY_STAR ? sphere_ : sphereLow_, n.mi, false, 3);
            break;
        case BODY_BLACK_HOLE:
            n.mi = matLit_->createInstance();
            n.mi->setParameter("baseColor", float4{0, 0, 0, 1});
            n.mi->setParameter("metallic", 0.0f);
            n.mi->setParameter("roughness", 1.0f);
            n.mi->setParameter("emissive", float4{0, 0, 0, 0});
            n.body = makeRenderable(sphere_, n.mi, false);
            n.ringMi = matRing_->createInstance();
            n.ringMi->setParameter("color", float4{1.0f, 0.35f, 0.08f, 0.15f});
            n.ringMi->setParameter("inner", float4{1.0f, 0.85f, 0.55f, 1.0f});
            n.ringMi->setParameter("bands", 14.0f);
            n.ringMi->setParameter("intensity", 8.0f);
            n.ring = makeRenderable(disc_, n.ringMi, false, 6);
            break;
        case BODY_WORMHOLE:
            n.mi = matLit_->createInstance();
            n.mi->setParameter("baseColor", float4{0.01f, 0.0f, 0.02f, 1});
            n.mi->setParameter("metallic", 0.0f);
            n.mi->setParameter("roughness", 1.0f);
            n.mi->setParameter("emissive", float4{0.05f, 0.0f, 0.12f, 0});
            n.body = makeRenderable(sphere_, n.mi, false);
            n.ringMi = matRing_->createInstance();
            n.ringMi->setParameter("color", float4{0.55f, 0.25f, 1.0f, 0.1f});
            n.ringMi->setParameter("inner", float4{0.75f, 0.6f, 1.0f, 0.9f});
            n.ringMi->setParameter("bands", 6.0f);
            n.ringMi->setParameter("intensity", 5.0f);
            n.ring = makeRenderable(disc_, n.ringMi, false, 6);
            break;
        case BODY_CRAFT:
        case BODY_SHUTTLE:
            n.mi = matLit_->createInstance();
            n.mi->setParameter("metallic", 0.7f);
            n.mi->setParameter("roughness", 0.3f);
            n.body = makeRenderable(cone_, n.mi, false);
            break;
        default: // debris
            n.mi = matLit_->createInstance();
            n.mi->setParameter("metallic", 0.1f);
            n.mi->setParameter("roughness", 0.9f);
            n.mi->setParameter("emissive", float4{0, 0, 0, 0});
            n.body = makeRenderable(sphereLow_, n.mi, false);
            break;
    }
    auto res = nodes_.emplace(b.id, n);
    return res.first->second;
}

void SolarScene::destroyNode(Node& n) {
    Engine& e = *engine_;
    for (Entity ent : {n.body, n.ring, n.marker}) {
        if (!ent) continue;
        scene_->remove(ent);
        e.destroy(ent);
        EntityManager::get().destroy(ent);
    }
    for (MaterialInstance* mi : {n.mi, n.ringMi, n.markerMi}) if (mi) e.destroy(mi);
    if (n.albedo) e.destroy(n.albedo);
    if (n.emissive) e.destroy(n.emissive);
    n = Node{};
}

void SolarScene::applyTexture(Node& n, TextureUpload& t) {
    if (!n.mi || (n.kind != BODY_PLANET && n.kind != BODY_MOON) || t.width == 0 || t.height == 0) return;
    Engine& e = *engine_;
    const uint8_t levels = uint8_t(1 + std::floor(std::log2(float(std::max(t.width, t.height)))));
    auto make = [&](std::vector<uint8_t>& px) -> Texture* {
        if (px.size() < size_t(t.width) * t.height * 4) return nullptr;
        Texture* tex = Texture::Builder()
                               .width(t.width)
                               .height(t.height)
                               .levels(levels)
                               .format(Texture::InternalFormat::SRGB8_A8)
                               .usage(Texture::Usage::DEFAULT | Texture::Usage::GEN_MIPMAPPABLE)
                               .build(e);
        auto* copy = new std::vector<uint8_t>(std::move(px));
        tex->setImage(e, 0, Texture::PixelBufferDescriptor(copy->data(), copy->size(), Texture::Format::RGBA, Texture::Type::UBYTE,
                                                           [](void*, size_t, void* user) { delete static_cast<std::vector<uint8_t>*>(user); },
                                                           copy));
        tex->generateMipmaps(e);
        return tex;
    };
    Texture* a = make(t.albedo);
    if (!a) return;
    Texture* em = t.emissive.empty() ? nullptr : make(t.emissive);
    if (n.albedo) e.destroy(n.albedo);
    if (n.emissive) e.destroy(n.emissive);
    n.albedo = a;
    n.emissive = em;
    TextureSampler s = globeSampler();
    n.mi->setParameter("albedo", a, s);
    n.mi->setParameter("emissive", em ? em : black_, s);
    n.textureVersion = t.version;
}

// ---------------------------------------------------------------------------------------------------------------
// per frame
// ---------------------------------------------------------------------------------------------------------------

void SolarScene::update(const WorldSnapshot& snap, const SystemPlacement& placement, double time) {
    frame_++;
    const SnapshotHeader& h = snap.header;
    const float k = placement.metresPerUnit(h.extent);
    const float sizeScale = placement.size / 0.6f; // 1 on the table

    // textures that arrived since the last frame
    std::vector<TextureUpload> ups;
    {
        std::lock_guard<std::mutex> g(uploadLock_);
        ups.swap(uploads_);
    }
    for (auto& u : ups) waitingTextures_[u.bodyId] = std::move(u);

    // the projector ring breathes
    if (rimMi_) rimMi_->setParameter("intensity", float(RIM_GLOW * (1.0 + 0.15 * std::sin(time * 1.7))));

    // the main star: the light, and every planet's sun direction
    Vec3 sunPos = placement.pose.transform({0, 0.25f * placement.size, 0});
    bool haveSun = false;
    for (const BodySnap& b : snap.bodies) {
        if (uint32_t(b.id) == h.mainStarId && (b.kind == BODY_STAR)) {
            sunPos = placement.gameToRoom(b.x, b.y, b.height, h.centerX, h.centerY, h.extent);
            haveSun = true;
            break;
        }
    }
    {
        auto& lm = engine_->getLightManager();
        auto li = lm.getInstance(sun_);
        const float dRef = 0.3f * placement.size, illum = 4.0f;
        lm.setPosition(li, {sunPos.x, sunPos.y, sunPos.z});
        lm.setIntensity(li, 4.0f * PI * dRef * dRef * illum);
        lm.setFalloff(li, std::max(2.0f, 6.0f * placement.size));
        (void) haveSun;
    }

    const Quat planeTurn = placement.pose.orientation;
    const bool galaxy = h.frameKind == FRAME_GALAXY;
    for (const BodySnap& b : snap.bodies) {
        Node& n = nodeFor(b);
        n.seen = frame_;
        auto wt = waitingTextures_.find(b.id);
        if (wt != waitingTextures_.end()) {
            applyTexture(n, wt->second);
            waitingTextures_.erase(wt);
        }
        Vec3 c = placement.gameToRoom(b.x, b.y, b.height, h.centerX, h.centerY, h.extent);
        float r = std::max(b.radius * k, galaxy ? 0.0015f * sizeScale : 0.0025f * sizeScale);
        Pose pose{c, planeTurn};
        switch (b.kind) {
            case BODY_PLANET:
            case BODY_MOON: {
                Quat tilt = Quat::axisAngle({0, 0, 1}, b.tilt * PI / 180.0f);
                Quat spin = Quat::axisAngle({0, 1, 0}, b.spin);
                pose.orientation = (planeTurn * tilt * spin).normalized();
                setTransform(n.body, pose, r);
                float4 tint = n.albedo ? float4{1, 1, 1, 1} : argbToLinear(b.color, 1.0f);
                n.mi->setParameter("tint", tint);
                Vec3 toSun = normalize(sunPos - c);
                n.mi->setParameter("sunDir", float3{toSun.x, toSun.y, toSun.z});
                float4 rim = (b.flags & BODY_ATMOSPHERE) ? argbToLinear(b.atmosphereColor | 0xFF000000u, 0.9f) : float4{0, 0, 0, 0};
                n.mi->setParameter("rim", rim);
                if (b.flags & BODY_RINGS) {
                    if (!n.ring) {
                        n.ringMi = matRing_->createInstance();
                        n.ringMi->setParameter("bands", 9.0f);
                        n.ringMi->setParameter("intensity", 1.8f);
                        n.ring = makeRenderable(planetRing_, n.ringMi, false, 5);
                    }
                    float4 rc = argbToLinear(b.ringColor, 0.55f);
                    n.ringMi->setParameter("color", rc);
                    n.ringMi->setParameter("inner", float4{rc.x, rc.y, rc.z, 0.25f});
                    Pose rp{c, (planeTurn * tilt).normalized()};
                    setTransform(n.ring, rp, r);
                }
                break;
            }
            case BODY_STAR:
            case BODY_GALAXY_STAR:
                setTransform(n.body, pose, r);
                n.mi->setParameter("color", argbToLinear(b.color, 1.0f));
                n.mi->setParameter("intensity", (b.kind == BODY_STAR ? 6.0f : 3.0f) * std::max(0.2f, b.glow > 0 ? b.glow : 1.0f));
                break;
            case BODY_BLACK_HOLE:
            case BODY_WORMHOLE: {
                setTransform(n.body, pose, r);
                Quat swirl = Quat::axisAngle({0, 1, 0}, float(std::fmod(time * (b.kind == BODY_WORMHOLE ? -0.9 : 0.6), 2 * PI)));
                Quat lean = Quat::axisAngle({1, 0, 0}, b.tilt * PI / 180.0f);
                setTransform(n.ring, Pose{c, (planeTurn * lean * swirl).normalized()}, r);
                break;
            }
            case BODY_CRAFT:
            case BODY_SHUTTLE: {
                float a = b.spin; // heading in the game plane
                pose.orientation = (planeTurn * Quat::axisAngle({0, 1, 0}, std::atan2(std::cos(a), std::sin(a)))).normalized();
                float s = std::max(r, (b.kind == BODY_SHUTTLE ? 0.0018f : 0.0035f) * sizeScale);
                setTransform(n.body, pose, s);
                n.mi->setParameter("baseColor", argbToLinear(b.color, 1.0f));
                float thrust = std::clamp(b.glow, 0.0f, 1.0f);
                n.mi->setParameter("emissive", float4{1.0f * thrust, 0.55f * thrust, 0.2f * thrust, 0});
                break;
            }
            default:
                setTransform(n.body, pose, r);
                n.mi->setParameter("baseColor", argbToLinear(b.color, 1.0f));
                break;
        }
        // selection / colony markers
        const uint32_t markFlags = b.flags & (BODY_SELECTED | BODY_COLONY | BODY_RIVAL | BODY_AIMED);
        if (markFlags) {
            if (!n.marker) {
                n.markerMi = matRing_->createInstance();
                n.markerMi->setParameter("bands", 0.0f);
                n.marker = makeRenderable(marker_, n.markerMi, false, 6);
            }
            float4 mc = (b.flags & (BODY_SELECTED | BODY_AIMED)) ? float4{1, 1, 1, 0.9f}
                       : (b.flags & BODY_COLONY)                 ? float4{0.33f, 0.9f, 0.4f, 0.8f}
                                                                 : argbToLinear(b.ringColor, 0.8f);
            n.markerMi->setParameter("color", mc);
            n.markerMi->setParameter("inner", mc);
            n.markerMi->setParameter("intensity", (b.flags & BODY_SELECTED) ? float(3.2 + 0.8 * std::sin(time * 4.0)) : 2.0f);
            float mr = (b.kind == BODY_CRAFT || b.kind == BODY_SHUTTLE) ? std::max(r, 0.004f * sizeScale) : r;
            setTransform(n.marker, Pose{c, planeTurn}, mr * 1.15f);
        } else if (n.marker) {
            scene_->remove(n.marker);
            engine_->destroy(n.marker);
            EntityManager::get().destroy(n.marker);
            engine_->destroy(n.markerMi);
            n.marker = {};
            n.markerMi = nullptr;
        }
    }
    // bodies that are gone
    for (auto it = nodes_.begin(); it != nodes_.end();) {
        if (it->second.seen != frame_) {
            destroyNode(it->second);
            it = nodes_.erase(it);
        } else {
            ++it;
        }
    }
    // textures for bodies never seen are dropped after a while
    if (waitingTextures_.size() > 256) waitingTextures_.clear();

    // paths: flat ribbons just above the plane
    ribbons_.begin();
    const Vec3 up = planeTurn.rotate({0, 1, 0});
    const float upv[3] = {up.x, up.y, up.z};
    for (const PathView& pv : snap.paths) {
        const uint32_t n = pv.info.pointCount;
        if (n < 2) continue;
        scratch_.resize(size_t(n) * 3);
        const float lift = 0.0008f * sizeScale;
        for (uint32_t i = 0; i < n; i++) {
            const float* q = &snap.points[size_t(pv.first + i) * 2];
            Vec3 p = placement.pose.transform({q[0] * k, lift, q[1] * k});
            scratch_[i * 3] = p.x;
            scratch_[i * 3 + 1] = p.y;
            scratch_[i * 3 + 2] = p.z;
        }
        float w = pv.info.width;
        if (w <= 0) {
            switch (pv.info.style) {
                case PATH_PREDICTION: w = 0.0022f; break;
                case PATH_ORBIT: w = 0.0009f; break;
                case PATH_HYPERLANE: w = 0.0016f; break;
                case PATH_ROUTE: w = 0.0010f; break;
                case PATH_CAPTURE_RING: w = 0.0012f; break;
                default: w = 0.0013f; break;
            }
        }
        ribbons_.addStrip(scratch_.data(), n, w * sizeScale, pv.info.color, upv, pv.info.style == PATH_TRAIL);
    }
    auto& rm = engine_->getRenderableManager();
    if (ribbons_.upload(*engine_)) {
        if (!ribbonBuilt_) {
            ribbonEntity_ = EntityManager::get().create();
            RenderableManager::Builder(1)
                    .boundingBox(ribbons_.bounds())
                    .geometry(0, RenderableManager::PrimitiveType::TRIANGLES, ribbons_.vb(), ribbons_.ib(), 0, ribbons_.indexCount())
                    .material(0, ribbonMi_)
                    .culling(false)
                    .castShadows(false)
                    .priority(5)
                    .build(*engine_, ribbonEntity_);
            scene_->addEntity(ribbonEntity_);
            ribbonBuilt_ = true;
        } else {
            auto ri = rm.getInstance(ribbonEntity_);
            rm.setGeometryAt(ri, 0, RenderableManager::PrimitiveType::TRIANGLES, ribbons_.vb(), ribbons_.ib(), 0, ribbons_.indexCount());
            rm.setAxisAlignedBoundingBox(ri, ribbons_.bounds());
            if (!scene_->hasEntity(ribbonEntity_)) scene_->addEntity(ribbonEntity_);
        }
    } else if (ribbonBuilt_ && scene_->hasEntity(ribbonEntity_)) {
        scene_->remove(ribbonEntity_);
    }
}

} // namespace ssxr
