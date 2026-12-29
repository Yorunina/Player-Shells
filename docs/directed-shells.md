# 定向躯体：给整合包作者的接入说明

空手潜行右键打开躯壳锻造炉。左槽放 8 个鲜活血肉，右槽不放东西就是普通躯体；放入 1 个分化核心才培育定向躯体。服务端校验通过后同时扣料，归点击「培育」的玩家。原来的单槽机器自动保留左槽库存。客户端和服务端都需要更新 Player Shells 并完整重启。

## 新增一种分化核心

基础版不预设核心物品或配方。整合包负责生存获取、成本、解锁和权限。仅用专属物品 ID 做核心，不读取物品自带的 NBT，也不要将鲜活血肉或装有其他物品的容器设为核心。以下使用回响碎片作为**仅供隔离测试的占位物**，不是正式配方。

1. 将核心物品加入 `data/playershells/tags/items/differentiation_cores.json`：

```json
{"replace": false, "values": ["minecraft:echo_shard"]}
```

2. 核心 `命名空间:物品路径` 对应 `data/命名空间/playershells/cores/物品路径.json`。示例为 `data/minecraft/playershells/cores/echo_shard.json`，复用主包已有玫瑰布局，按目标槽号分配基础器官，不额外给予玫瑰器官：

```json
{
  "defaultChestCavity": [
    {
      "item": "kubejs:rib",
      "position": 0
    },
    {
      "item": "kubejs:lung",
      "position": 1
    },
    {
      "item": "kubejs:heart",
      "position": 3
    },
    {
      "item": "kubejs:lung",
      "position": 4
    },
    {
      "item": "kubejs:rib",
      "position": 5
    },
    {
      "item": "kubejs:appendix",
      "position": 6
    },
    {
      "item": "kubejs:spleen",
      "position": 7
    },
    {
      "item": "kubejs:spine",
      "position": 8
    },
    {
      "item": "kubejs:stomach",
      "position": 9
    },
    {
      "item": "kubejs:liver",
      "position": 10
    },
    {
      "item": "kubejs:muscle",
      "position": 11
    },
    {
      "item": "kubejs:intestine",
      "position": 12
    },
    {
      "item": "kubejs:kidney",
      "position": 13
    },
    {
      "item": "kubejs:kidney",
      "position": 14
    },
    {
      "item": "kubejs:intestine",
      "position": 15
    },
    {
      "item": "kubejs:muscle",
      "position": 2
    }
  ],
  "inventoryType": "kubejs:rose"
}
```

这里的 `inventoryType` 是 Chest Cavity 的布局 ID，不是 `cc_types` 路径。模板只定义布局和初生器官，不加载生物种类或基础分数。初生器官清单不可为空，每条一件，位置从 0 开始且不重复。服务端按已加载布局检查格数和物品注册；制作者仍须单独验证维生能力。缺失配置、未知布局、非法槽位等不扣料、不改成普通培育。修改模板只影响新培育的躯体；存在活体时不要删除或缩小其依赖的布局。

3. 可选：在语言文件中用 `playershells.layout.kubejs.rose` 显示此布局的名字；没有翻译时轮盘显示「定向躯体」。配套界面贴图位于整合包 `kubejs/assets/playershells/textures/gui/`，更新客户端时与模组一同分发。KubeJS 的数据包根目录为 `kubejs/data`。测试样例不应直接发布。

## 存续与结算

- `playershells:body` 是随躯体存储的身份，包含独立 UUID、核心 ID 和布局 ID。当前身体为 `playerType == 'playershells:innate'` 时，新增换腔脚本应在扣料、销毁器官、发放进度之前退出。服务端也拦截直接换布局、注射器、换腔盒和起源迁移。普通开胸装卸不锁定。
- 只允许手动换入；切出、重登和跨维不消耗生命。图腾救活不消耗躯体。死亡不能继承该胸腔和核心；普通库存遵循 Player Shells 原有结算，胸腔中仍装着的器官（含初生器官）以物品形式掉落。启用保留物品时在回归位置释放，不直接塞进原身胸腔。
- 这不是把玩家整体回滚到上一次保存。回退模组前应先备份世界和同版配置，不能用旧版直接读含有定向躯体和第二槽物品的存档。