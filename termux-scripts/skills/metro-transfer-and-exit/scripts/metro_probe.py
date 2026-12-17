#!/usr/bin/env python3
"""Zero-dependency metro topology, exit status, and official 3D floor-map fetcher for mobile AI agents."""
from collections import deque
import json
import os
from pathlib import Path
import re
import sys
import tempfile
import urllib.request

UA = {"User-Agent": "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36"}

CITY_CODES = {
    "上海": ("3100", "shanghai"), "sh": ("3100", "shanghai"),
    "北京": ("1100", "beijing"), "bj": ("1100", "beijing"),
    "广州": ("4401", "guangzhou"), "gz": ("4401", "guangzhou"),
    "深圳": ("4403", "shenzhen"), "sz": ("4403", "shenzhen"),
    "成都": ("5101", "chengdu"), "杭州": ("3301", "hangzhou"),
    "南京": ("3201", "nanjing"), "武汉": ("4201", "wuhan"),
    "西安": ("6101", "xian"), "重庆": ("5000", "chongqing"),
    "苏州": ("3205", "suzhou"), "天津": ("1200", "tianjin"),
}


def fetch_bytes(url: str, timeout: int = 8) -> bytes:
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read()


def fetch_json(url: str, timeout: int = 8):
    return json.loads(fetch_bytes(url, timeout).decode("utf-8", errors="replace"))


def norm_station(s: str) -> str:
    s = s.strip()
    for suf in ("(地铁站)", "（地铁站）", "地铁站", "站"):
        if len(s) > len(suf) + 1 and s.endswith(suf):
            s = s[: -len(suf)]
    return s


def cmd_route(city_key: str, src_raw: str, dst_raw: str) -> int:
    key = city_key.lower().replace("市", "")
    if key not in CITY_CODES:
        print(f"Unsupported city '{city_key}'. Supported: {', '.join(k for k in CITY_CODES if len(k) != 2)}")
        return 1
    adcode, slug = CITY_CODES[key]
    data = fetch_json(f"https://map.amap.com/service/subway?srhdata={adcode}_drw_{slug}.json")
    src, dst = norm_station(src_raw), norm_station(dst_raw)

    # Build directed adjacency over (station, line_name)
    lines = {}
    station_lines = {}
    all_names = set()
    for ln in data.get("l", []):
        lname = ln.get("kn") or ln.get("ln") or ""
        is_loop = str(ln.get("lo", "0")) == "1"
        sts = [st.get("n", "") for st in ln.get("st", []) if st.get("n")]
        if not sts:
            continue
        lines[lname] = (sts, is_loop)
        for s in sts:
            all_names.add(s)
            station_lines.setdefault(s, []).append(lname)

    def match_name(q: str) -> str:
        if q in all_names:
            return q
        hits = [n for n in sorted(all_names) if q in n or n in q]
        return hits[0] if len(hits) == 1 else ""

    s_name, d_name = match_name(src), match_name(dst)
    if not s_name or not d_name:
        for label, raw, resolved in (("起点", src, s_name), ("终点", dst, d_name)):
            if not resolved:
                cands = [n for n in sorted(all_names) if any(ch in n for ch in raw)][:12]
                print(f"[未精确匹配{label} '{raw}'] 线网内无此站名，相近候选: {', '.join(cands)}")
        return 1

    # Dijkstra / BFS minimizing (transfers * 4.5 + stops)
    import heapq
    pq = []
    best = {}
    for lname in station_lines.get(s_name, []):
        state = (s_name, lname)
        best[state] = 0.0
        heapq.heappush(pq, (0.0, 0, 0, [(s_name, lname, "")]))

    solutions = []
    seen_TransferSigs = set()
    while pq and len(solutions) < 3:
        cost, xfers, stops, path = heapq.heappop(pq)
        cur_s, cur_l, _ = path[-1]
        if cost > best.get((cur_s, cur_l), 1e9) + 0.01:
            continue
        if cur_s == d_name:
            # Summarize legs
            legs = []
            seg_start = path[0][0]
            seg_line = path[0][1]
            seg_nodes = [path[0][0]]
            for st_n, ln_n, _ in path[1:]:
                if ln_n == seg_line:
                    seg_nodes.append(st_n)
                else:
                    legs.append((seg_line, seg_nodes))
                    seg_line = ln_n
                    seg_nodes = [st_n]
            legs.append((seg_line, seg_nodes))
            sig = tuple((ln_n, ns[0], ns[-1]) for ln_n, ns in legs)
            if sig not in seen_TransferSigs:
                seen_TransferSigs.add(sig)
                solutions.append((xfers, stops, legs))
            continue

        # 1) Move along cur_l
        sts, is_loop = lines[cur_l]
        n = len(sts)
        idxs = [i for i, x in enumerate(sts) if x == cur_s]
        for idx in idxs:
            neighbors = []
            if idx + 1 < n:
                neighbors.append(sts[idx + 1])
            elif is_loop:
                neighbors.append(sts[0])
            if idx - 1 >= 0:
                neighbors.append(sts[idx - 1])
            elif is_loop:
                neighbors.append(sts[n - 1])
            for nxt in neighbors:
                if any(p[0] == nxt for p in path):
                    continue
                nc = cost + 1.0
                if nc <= best.get((nxt, cur_l), 1e9) + 2.5:
                    if nc < best.get((nxt, cur_l), 1e9):
                        best[(nxt, cur_l)] = nc
                    heapq.heappush(pq, (nc, xfers, stops + 1, path + [(nxt, cur_l, "")]))

        # 2) Transfer at cur_s
        if len(path) > 1 and xfers < 3:
            for nl in station_lines.get(cur_s, []):
                if nl != cur_l and not any(p[1] == nl for p in path):
                    nc = cost + 4.5
                    if nc <= best.get((cur_s, nl), 1e9) + 2.5:
                        if nc < best.get((cur_s, nl), 1e9):
                            best[(cur_s, nl)] = nc
                        heapq.heappush(pq, (nc, xfers + 1, stops, path + [(cur_s, nl, "xfer")]))

    print(f"=== {city_key}地铁现行线网拓扑路径：{s_name} -> {d_name} ===")
    for rank, (xfers, stops, legs) in enumerate(solutions, 1):
        print(f"\n[候选方案 {rank}] 共 {stops} 站 · 换乘 {xfers} 次")
        for seg_i, (lname, ns) in enumerate(legs, 1):
            sts, is_loop = lines[lname]
            s0, s1 = ns[0], ns[1]
            i0 = sts.index(s0)
            n = len(sts)
            fwd = (sts[(i0 + 1) % n] == s1) if is_loop else (i0 + 1 < n and sts[i0 + 1] == s1)
            if is_loop:
                # For Shanghai Line 4: check clockwise (内圈: 宜山路->虹桥路->中山公园->曹杨路->镇坪路->上海火车站->世纪大道)
                loop_hint = f"环线（下一站：{s1}，请以站台『往 {s1} 方向』核对内/外圈）"
                if "上海" in city_key or key == "sh":
                    # In AMap 3100_drw_shanghai.json verify exact neighbor order for Line 4
                    sh4_inner_Sample = ("曹杨路", "镇坪路"), ("镇坪路", "中潭路"), ("中潭路", "上海火车站"), ("世纪大道", "浦东大道"), ("宜山路", "虹桥路")
                    sh4_outer_Sample = ("上海火车站", "中潭路"), ("中潭路", "镇坪路"), ("世纪大道", "浦电路"), ("浦东大道", "世纪大道")
                    # General clockwise check via index delta along Line 4 list
                    i_caoyang = sts.index("曹杨路") if "曹杨路" in sts else -1
                    i_zhenping = sts.index("镇坪路") if "镇坪路" in sts else -1
                    if i_caoyang >= 0 and i_zhenping >= 0:
                        inner_is_fwd = ((i_caoyang + 1) % n == i_zhenping)
                        ring_name = "内圈（顺时针）" if (fwd == inner_is_fwd) else "外圈（逆时针）"
                        loop_hint = f"{ring_name} · 下一站：{s1}"
                dir_str = loop_hint
            else:
                term = sts[-1] if fwd else sts[0]
                dir_str = f"往 {term} 方向（下一站：{s1}）"
            print(f"  第{seg_i}段: {lname} | {ns[0]} -> {ns[-1]}（{len(ns)-1}站）| {dir_str}")
            print(f"         途经: {' -> '.join(ns)}")
    return 0


def sh_station(line_no: str, station_raw: str, dl_dir: Path, save_street: bool = False) -> None:
    line_num = re.sub(r"\D", "", line_no)
    if not line_num:
        print(f"Invalid Shanghai line number: {line_no}")
        return
    station = norm_station(station_raw)
    base = "https://m.shmetro.com/interface/metromap/metromap.aspx?func="
    rows = fetch_json(f"{base}lineStations&line={int(line_num)}")["levels"][0]["locations"]
    matches = [r for r in rows if r.get("title") == station]
    if not matches:
        matches = [r for r in rows if station in r.get("title", "") or r.get("title", "") in station]
    if not matches:
        avail = ", ".join(r.get("title", "") for r in rows)
        print(f"[上海地铁 {line_num}号线未找到 '{station}'] 该线全部站点: {avail}")
        return

    sid = matches[0]["id"].removeprefix("station")
    idx = rows.index(matches[0])
    prev_st = rows[idx - 1]["title"] if idx > 0 else "(终点)"
    next_st = rows[idx + 1]["title"] if idx + 1 < len(rows) else "(终点)"
    st_name = matches[0]["title"]

    info_list = fetch_json(f"{base}stationInfo&stat_id={sid}")
    data = info_list[0] if info_list else {}

    print(f"\n=== 上海地铁 {line_num}号线 · {st_name}站 (stat_id={sid}) ===")
    print(f"  站序邻站: [{rows[0]['title']}端] ... {prev_st} <-> 【{st_name}】 <-> {next_st} ... [{rows[-1]['title']}端]")

    # Parse exits
    raw_ent = json.loads(data.get("entrance_info") or "{}")
    groups = raw_ent.get("line", [raw_ent]) if isinstance(raw_ent, dict) else []
    exits_out = []
    for g in groups:
        ltag = str(g.get("lineno") or "").strip()
        prefix = f"[{ltag}号线站区] " if ltag else ""
        for item in g.get("entrance", []) or []:
            alias = item.get("id_alias") or str(item.get("id") or "")
            desc = (item.get("description") or "").strip()
            status = str(item.get("status", "1"))
            flag = "" if status == "1" else f" ⚠️异常/关闭(status={status}，勿作唯一推荐)"
            exits_out.append(f"    - {prefix}{alias}: {desc or '(无地面描述)'}{flag}")
    if exits_out:
        print("  官方登记出入口（核实真实存在性，严禁臆造未列出的编号）:")
        print("\n".join(exits_out))
    else:
        print("  官方登记出入口: (接口未返回数字口，可能为枢纽AB/CD区，请结合站层图确认)")

    # Parse elevators & toilets as orientation clues ONLY
    for field_key, inner_key, title in (
        ("elevator", "elevator", "无障碍电梯方位参考（仅作车头/车尾方向辅助，严禁直接当普通换乘扶梯）"),
        ("toilet_position", "toilet", "卫生间车头/车尾参考（可用于交叉核对行车方向与内/外圈）"),
    ):
        raw_obj = json.loads(data.get(field_key) or "{}")
        items_txt = []
        if isinstance(raw_obj, dict):
            sub_groups = raw_obj.get("line") or [raw_obj]
            for g in sub_groups:
                g_line = g.get("lineno")
                for it in g.get(inner_key, []) or []:
                    ln_s = f"[{it.get('lineno') or g_line}号线] " if (it.get("lineno") or g_line) else ""
                    items_txt.append(f"    - {ln_s}{(it.get('description') or '').strip()}")
        if items_txt:
            print(f"  {title}:")
            print("\n".join(items_txt))

    # Download official 3D station floor map JPG
    dl_dir.mkdir(parents=True, exist_ok=True)
    zct_url = f"https://service.shmetro.com/skin/zct/{sid}.jpg"
    zct_path = dl_dir / f"zct_{sid}_L{line_num}_{st_name}.jpg"
    try:
        img = fetch_bytes(zct_url, timeout=10)
        if len(img) > 5000 and img[:2] == b"\xff\xd8":
            zct_path.write_bytes(img)
            print(f"  ★ 官方高清站层立体图已下载: {zct_path} ({len(img)//1024} KB) <- 请用 read_file / view_image 查看该图判读【行车方向箭头】与【换乘扶梯/目标出口】端位！")
        else:
            print(f"  站层图下载非JPG: {zct_url}")
    except Exception as exc:
        print(f"  站层图下载失败 ({zct_url}): {exc}")

    if save_street and data.get("street_pic"):
        sp_url = data["street_pic"]
        if sp_url.startswith("/"):
            sp_url = "https://service.shmetro.com" + sp_url
        elif not sp_url.startswith("http"):
            sp_url = f"https://service.shmetro.com/skin/jqt/{sid}.jpg"
        sp_path = dl_dir / f"street_{sid}_{st_name}.jpg"
        try:
            simg = fetch_bytes(sp_url, timeout=10)
            if len(simg) > 5000:
                sp_path.write_bytes(simg)
                print(f"  街区出口分布图已下载: {sp_path}")
        except Exception:
            pass


def main(argv: list[str]) -> int:
    if len(argv) < 2 or argv[1] in ("-h", "--help", "help"):
        print(
            "Usage:\n"
            "  metro-probe route <城市> <起点站> <终点站>          # 查最新线网拓扑、换乘站与准确内/外圈/终点方向\n"
            "  metro-probe sh <几号线>:<站名> [<几号线>:<站名>...] # 查上海站点真实出口(含关闭状态)并下载官方高清站层立体图JPG\n"
            "Examples:\n"
            "  metro-probe route 上海 龙耀路 上海火车站\n"
            "  metro-probe sh 11:曹杨路 3:上海火车站 4:上海火车站"
        )
        return 0

    sub = argv[1]
    if sub == "route" and len(argv) >= 5:
        return cmd_route(argv[2], argv[3], argv[4])
    if sub == "sh" and len(argv) >= 3:
        tmp_root = Path(os.environ.get("TMPDIR") or tempfile.gettempdir()) / "metro-maps"
        save_street = "--street" in argv
        for spec in argv[2:]:
            if spec.startswith("--"):
                continue
            if ":" in spec:
                ln, st = spec.split(":", 1)
                sh_station(ln, st, tmp_root, save_street)
            else:
                print(f"参数格式应为 <线路号>:<站名>，收到: {spec}")
        return 0

    print("参数错误，运行 metro-probe --help 查看用法。")
    return 1


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
