// The 3D world in Filament: the observatory (starfield, war table), the star system or galaxy from the newest world
// snapshot, and the lighting. Owned and driven by the render thread; only queueTexture() may be called from others.
#pragma once

#include "meshes.h"
#include "world_snapshot.h"
#include "xr_math.h"

#include <filament/Engine.h>
#include <filament/Material.h>
#include <filament/MaterialInstance.h>
#include <filament/Scene.h>
#include <filament/Texture.h>
#include <utils/Entity.h>

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace filament::gltfio {
class AssetLoader;
class FilamentAsset;
class MaterialProvider;
class ResourceLoader;
class TextureProvider;
} // namespace filament::gltfio

namespace ssxr {

/** a baked surface from Java (BodyRenderer.bakeSphereTextures), as RGBA8 bytes */
struct TextureUpload {
    int32_t bodyId = 0;
    int32_t version = 0;
    uint32_t width = 0, height = 0;
    std::vector<uint8_t> albedo, emissive; // emissive may be empty
};

struct SceneOptions {
    std::string tableModelPath; // a .glb war table; empty or missing: the procedural one
    bool lowQuality = false;    // Quest 2: coarser meshes
};

class SolarScene {
public:
    bool init(filament::Engine* engine, const SceneOptions& options);
    void destroy();

    /** any thread: a texture to upload on the next update() */
    void queueTexture(TextureUpload&& t);

    /** VR shows the observatory and the table; AR hides both so the room shows through */
    void setPassthrough(bool on);
    /** where the war table stands (its base on the floor, facing the player) */
    void setTableAnchor(const Pose& floorPose);
    const Pose& tableAnchor() const { return tableAnchor_; }
    /** the faint beam the table projects the HUD with: from the table top up to the panel's bottom edge */
    void setHologram(bool visible, const Pose& panel, float width, float height);

    /** one hand or controller this frame: its joints (hands only) and its pointer ray */
    struct HandVisual {
        const Vec3* joints = nullptr; // HandJoints::COUNT of them, or null: no hand to draw
        const float* radii = nullptr;
        bool ray = false;             // draw the pointer ray from rayStart to rayEnd
        Vec3 rayStart, rayEnd;
        bool cursor = false;          // the ray hits something: a dot at rayEnd
        float press = 0;              // 0..1, how far the pinch / trigger is pulled
    };
    /** render thread, every frame: the player's hands and pointers (both, or hidden when absent) */
    void setHands(const HandVisual hands[2], const Vec3& head);

    /** brings the scene in line with the snapshot; `time` in seconds, for animation */
    void update(const WorldSnapshot& snap, const SystemPlacement& placement, double time);

    filament::Scene* scene() const { return scene_; }
    bool tableFromModel() const { return tableAsset_ != nullptr; }
    size_t bodyNodeCount() const { return nodes_.size(); }

private:
    struct Node {
        uint32_t kind = 0;
        utils::Entity body, ring, marker;
        filament::MaterialInstance* mi = nullptr;
        filament::MaterialInstance* ringMi = nullptr;
        filament::MaterialInstance* markerMi = nullptr;
        filament::Texture* albedo = nullptr;
        filament::Texture* emissive = nullptr;
        int32_t textureVersion = 0;
        uint64_t seen = 0;
    };

    Node& nodeFor(const BodySnap& b);
    void destroyNode(Node& n);
    utils::Entity makeRenderable(const Mesh& mesh, filament::MaterialInstance* mi, bool castShadows, uint8_t priority = 4);
    void setTransform(utils::Entity e, const Pose& pose, float scale);
    void applyTexture(Node& n, TextureUpload& t);
    void buildObservatory();
    void buildProceduralTable();
    bool loadTableModel(const std::string& path);
    void placeTable();

    filament::Engine* engine_ = nullptr;
    filament::Scene* scene_ = nullptr;
    SceneOptions options_;
    bool passthrough_ = false;
    uint64_t frame_ = 0;

    filament::Material *matPlanet_ = nullptr, *matLit_ = nullptr, *matGlow_ = nullptr, *matRing_ = nullptr, *matVertex_ = nullptr, *matStar_ = nullptr;
    filament::Texture *white_ = nullptr, *black_ = nullptr;
    Mesh sphere_, sphereLow_, cone_, planetRing_, disc_, marker_, pedestal_, dish_, tableRim_, starfield_;

    std::unordered_map<int32_t, Node> nodes_;
    std::mutex uploadLock_;
    std::vector<TextureUpload> uploads_;
    std::unordered_map<int32_t, TextureUpload> waitingTextures_; // arrived before their body

    utils::Entity sun_;
    RibbonBatch ribbons_;
    utils::Entity ribbonEntity_;
    filament::MaterialInstance* ribbonMi_ = nullptr;
    bool ribbonBuilt_ = false;
    std::vector<float> scratch_;

    // the observatory
    utils::Entity sky_;
    filament::MaterialInstance* skyMi_ = nullptr;
    std::vector<utils::Entity> tableParts_;
    // hands and pointers
    void buildHands();
    std::vector<utils::Entity> jointEntities_; // 2 x 26
    utils::Entity cursors_[2];
    filament::MaterialInstance *jointMi_ = nullptr, *cursorMi_[2]{}, *pointerMi_ = nullptr;
    RibbonBatch pointerRibbons_;
    utils::Entity pointerEntity_;
    bool pointerBuilt_ = false;
    Mesh beam_;
    utils::Entity beamEntity_;
    filament::MaterialInstance* beamMi_ = nullptr;
    float beamW_ = 0, beamH_ = 0;
    std::vector<filament::MaterialInstance*> tableMis_;
    filament::MaterialInstance* rimMi_ = nullptr;
    Pose tableAnchor_;

    filament::gltfio::MaterialProvider* gltfMaterials_ = nullptr;
    filament::gltfio::AssetLoader* gltfLoader_ = nullptr;
    filament::gltfio::ResourceLoader* gltfResources_ = nullptr;
    filament::gltfio::TextureProvider* gltfTextures_ = nullptr;
    filament::gltfio::FilamentAsset* tableAsset_ = nullptr;
    float tableModelScale_ = 1.0f;
    float tableModelLift_ = 0.0f;
};

} // namespace ssxr
