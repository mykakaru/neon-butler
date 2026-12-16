#!/data/data/com.termux/files/usr/bin/python3
import argparse, datetime, html, json, os, pathlib, re, subprocess, sys, time

HOME = pathlib.Path.home()
WORKDIR = HOME / 'neon-agent'
REPORT_DIR = pathlib.Path('/sdcard/Download/NeonReports')
LOG_DIR = WORKDIR / 'logs'
STATE_FILE = REPORT_DIR / '.neon_state.json'
LOG_DIR.mkdir(parents=True, exist_ok=True)
try:
    REPORT_DIR.mkdir(parents=True, exist_ok=True)
except Exception:
    REPORT_DIR = WORKDIR / 'reports'
    REPORT_DIR.mkdir(parents=True, exist_ok=True)
    STATE_FILE = REPORT_DIR / '.neon_state.json'

MODEL_PREFIXES = [
    (re.compile(r'^/(?:hl|氢低|氢快)\s+', re.I), 'gemini-4-hydrogen', 'low', '氢基米'),
    (re.compile(r'^/(?:hm|氢中)\s+', re.I), 'gemini-4-hydrogen', 'medium', '氢基米'),
    (re.compile(r'^/(?:hh|氢高)\s+', re.I), 'gemini-4-hydrogen', 'high', '氢基米'),
    (re.compile(r'^/(?:hx|氢满)\s+', re.I), 'gemini-4-hydrogen', 'xhigh', '氢基米'),
    (re.compile(r'^/(?:h|hydrogen|氢)\s+', re.I), 'gemini-4-hydrogen', 'low', '氢基米'),
    (re.compile(r'^/(?:c|carbon|碳)\s+', re.I), 'gemini-4-carbon', 'high', '碳基米'),
    (re.compile(r'^/(?:nx|氖满)\s+', re.I), 'gemini-4-neon', 'xhigh', 'Neon'),
    (re.compile(r'^/(?:n|neon|氖)\s+', re.I), 'gemini-4-neon', 'medium', 'Neon'),
    (re.compile(r'^/(?:o|opus)\s+', re.I), 'claude-opus-5-5', 'medium', 'Opus'),
]

EFFORT_SUFFIX_RE = re.compile(r'-(low|medium|high|xhigh|max)$', re.I)

def normalize_effort(effort):
    e = (effort or 'low').strip().lower()
    if e in ('max', 'x', 'xhigh'):
        return 'xhigh'
    if e in ('h', 'high'):
        return 'high'
    if e in ('m', 'med', 'medium'):
        return 'medium'
    return 'low'

def resolve_model_and_effort(raw_model, raw_effort):
    m_in = (raw_model or 'gemini-4-hydrogen-low').strip().lower()
    embedded_effort = None
    m_suf = EFFORT_SUFFIX_RE.search(m_in)
    if m_suf:
        embedded_effort = normalize_effort(m_suf.group(1))
        base = m_in[:m_suf.start()]
    else:
        base = m_in

    if 'neon' in base:
        base_cli, label, supports_xhigh = 'gemini-4-neon', 'Neon', True
    elif 'carbon' in base:
        base_cli, label, supports_xhigh = 'gemini-4-carbon', '碳基米', False
    elif 'opus' in base:
        base_cli, label, supports_xhigh = 'claude-opus-5-5', 'Opus', False
    else:
        base_cli, label, supports_xhigh = 'gemini-4-hydrogen', '氢基米', True

    effort = normalize_effort(raw_effort if raw_effort else (embedded_effort or 'low'))
    if not supports_xhigh and effort == 'xhigh':
        effort = 'high'

    return f'{base_cli}-{effort}', effort, label

def parse_model_prefix(raw_prompt):
    text = raw_prompt.strip()
    for pat, base_cli, effort, label in MODEL_PREFIXES:
        m = pat.match(text)
        if m:
            return base_cli, effort, label, text[m.end():].strip()
    return None, None, '氢基米', text

def clean_line_for_display(line):
    s = line.strip()
    s = re.sub(r'\[([^\]]+)\]\([^)]+\)', r'\1', s)
    s = re.sub(r'(?:https?|androidamap|taobao|openapp\.jdmobile|pinduoduo)://\S+', '', s)
    s = re.sub(r'^[#*>\s]+', '', s)
    s = re.sub(r'^[-*•]\s+', '• ', s)
    s = re.sub(r'\*\*(.+?)\*\*', r'\1', s)
    s = re.sub(r'`([^`]+)`', r'\1', s)
    s = re.sub(r'\s{2,}', ' ', s).strip()
    return s

def extract_summary_and_receipt(out_text):
    summary = ''
    receipt_lines = []
    for raw in out_text.splitlines():
        t = raw.strip()
        if not t or t.startswith('```') or t in ('---', '***') or t.startswith('|'):
            continue
        if t.startswith('正在'):
            continue
        cleaned = clean_line_for_display(t)
        if len(cleaned) < 2:
            continue
        if not summary:
            summary = cleaned.lstrip('• ').strip()[:72]
        if len(receipt_lines) < 35:
            receipt_lines.append(cleaned)
    if not summary:
        summary = '回复已生成，点击查看完整回执'
    receipt = '\n'.join(receipt_lines)[:1600].strip() or summary
    return summary, receipt

def write_state(
    status,
    model_label,
    model_id,
    effort='low',
    task='',
    started_at=0,
    pid=0,
    latest_report='',
    latest_summary='',
    latest_receipt='',
    unread=False,
):
    existing = {}
    try:
        if STATE_FILE.exists():
            existing = json.loads(STATE_FILE.read_text(encoding='utf-8'))
    except Exception:
        existing = {}
    data = {
        'status': status,
        'model': model_label or existing.get('model', '氢基米'),
        'modelId': model_id or existing.get('modelId', 'gemini-4-hydrogen-low'),
        'effort': effort or existing.get('effort', 'low'),
        'task': task,
        'startedAt': started_at,
        'updatedAt': int(time.time() * 1000),
        'pid': pid,
        'latestReport': latest_report or existing.get('latestReport', ''),
        'latestSummary': latest_summary or existing.get('latestSummary', ''),
        'latestReceipt': latest_receipt or existing.get('latestReceipt', ''),
        'unread': unread if latest_report else existing.get('unread', False),
    }
    try:
        tmp = STATE_FILE.with_suffix('.tmp')
        tmp.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding='utf-8')
        tmp.replace(STATE_FILE)
    except Exception:
        pass

def md_to_html(md_text, title, model_label='氢基米'):
    lines = md_text.splitlines()
    out, in_table, in_ul, in_code = [], False, False, False

    def fmt_inline(s):
        s = html.escape(s)
        s = re.sub(r'\[([^\]]+)\]\(((?:https?|androidamap|taobao|openapp\.jdmobile|pinduoduo)://[^\s\)]+)\)', r'<a href="\2">\1</a>', s)
        s = re.sub(r'(?<!href=")(?<!">)((?:https?|androidamap)://[^\s<]+)', r'<a href="\1">\1</a>', s)
        s = re.sub(r'\*\*(.+?)\*\*', r'<strong>\1</strong>', s)
        s = re.sub(r'`([^`]+)`', r'<code>\1</code>', s)
        return s

    for line in lines:
        if line.strip().startswith('```'):
            out.append('</code></pre>' if in_code else '<pre><code>')
            in_code = not in_code
            continue
        if in_code:
            out.append(html.escape(line))
            continue
        stripped = line.strip()
        if '|' in stripped and stripped.startswith('|') and stripped.endswith('|'):
            cells = [c.strip() for c in stripped.strip('|').split('|')]
            if all(re.match(r'^:?-+:?$', c) for c in cells):
                continue
            if not in_table:
                if in_ul:
                    out.append('</ul>'); in_ul = False
                out.append('<div class="tbl-wrap"><table><thead><tr>' + ''.join(f'<th>{fmt_inline(c)}</th>' for c in cells) + '</tr></thead><tbody>')
                in_table = True
            else:
                out.append('<tr>' + ''.join(f'<td>{fmt_inline(c)}</td>' for c in cells) + '</tr>')
            continue
        elif in_table:
            out.append('</tbody></table></div>'); in_table = False

        if re.match(r'^[-*]\s+', stripped):
            if not in_ul:
                out.append('<ul>'); in_ul = True
            out.append(f'<li>{fmt_inline(re.sub(r"^[-*]\\s+", "", stripped))}</li>')
            continue
        elif in_ul:
            out.append('</ul>'); in_ul = False

        if stripped.startswith('### '): out.append(f'<h3>{fmt_inline(stripped[4:])}</h3>')
        elif stripped.startswith('## '): out.append(f'<h2>{fmt_inline(stripped[3:])}</h2>')
        elif stripped.startswith('# '): out.append(f'<h1>{fmt_inline(stripped[2:])}</h1>')
        elif stripped == '---': out.append('<hr>')
        elif stripped: out.append(f'<p>{fmt_inline(stripped)}</p>')

    if in_table: out.append('</tbody></table></div>')
    if in_ul: out.append('</ul>')
    if in_code: out.append('</code></pre>')
    body = '\n'.join(out)
    return f"""<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>{html.escape(title)}</title><style>body{{margin:0;padding:16px 14px 40px;background:#15111b;color:#f5f0fa;font:15px/1.6 -apple-system,sans-serif;}}a{{color:#c9a7ff;}}table{{border-collapse:collapse;width:100%;}}th,td{{border:1px solid #3a3046;padding:6px 8px;}}th{{background:#2a2234;}}</style></head><body>{body}</body></html>"""

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--model', default=None)
    parser.add_argument('--effort', default=None)
    parser.add_argument('--audio', default=None)
    parser.add_argument('--prompt-file', default=None)
    parser.add_argument('prompt_parts', nargs='*')
    args = parser.parse_args()

    raw_prompt = ''
    if args.prompt_file and pathlib.Path(args.prompt_file).exists():
        raw_prompt = pathlib.Path(args.prompt_file).read_text(encoding='utf-8').strip()
        try:
            pathlib.Path(args.prompt_file).unlink(missing_ok=True)
        except Exception:
            pass
    elif args.prompt_parts:
        raw_prompt = ' '.join(args.prompt_parts).strip()

    if not raw_prompt and not args.audio:
        sys.exit(0)

    prefix_model, prefix_effort, _, prompt = parse_model_prefix(raw_prompt)
    model_id, effort, model_label = resolve_model_and_effort(
        args.model or prefix_model or 'gemini-4-hydrogen-low',
        args.effort or prefix_effort,
    )

    if args.audio and not prompt:
        prompt = '请听取用户附带的语音文件并按其中需求完成任务。'

    ts = datetime.datetime.now().strftime('%Y%m%d_%H%M%S')
    short_q = prompt.replace('\n', ' ')[:90]

    # Preserve startedAt if NeonButler already wrote optimistic running state recently
    started_ms = int(time.time() * 1000)
    try:
        if STATE_FILE.exists():
            prev = json.loads(STATE_FILE.read_text(encoding='utf-8'))
            if prev.get('status') == 'running' and prev.get('startedAt', 0) > 0:
                if started_ms - int(prev['startedAt']) < 20_000:
                    started_ms = int(prev['startedAt'])
    except Exception:
        pass

    subprocess.run(['termux-wake-lock'], check=False)
    write_state('running', model_label, model_id, effort=effort, task=short_q, started_at=started_ms, pid=os.getpid())

    env = os.environ.copy()
    env['HOME'] = str(HOME)
    env['PREFIX'] = '/data/data/com.termux/files/usr'
    env['TMPDIR'] = '/data/data/com.termux/files/usr/tmp'
    env['TERMUX_VERSION'] = env.get('TERMUX_VERSION', '0.118.1')
    env['PATH'] = f"{HOME / '.local/bin'}:{HOME / 'bin'}:/data/data/com.termux/files/usr/bin:{env.get('PATH', '')}"
    log_path = LOG_DIR / f'{ts}.log'

    audio_note = ''
    if args.audio:
        audio_note = f"\n\n【附带用户原声语音文件】路径：`{args.audio}`。请直接用你的原生音频读取能力（或工具读取该文件）听取语音里的真实需求，再结合文字需求一并完成。\n"

    failed = False
    try:
        full_prompt = (
            f"用户通过手机「氖喵管家」派发了以下任务：\n\n"
            f"{prompt}{audio_note}\n\n"
            f"输出格式硬性要求：\n"
            f"1. 第一行必须是自包含的直接结论（不超过 65 个汉字，零铺垫、零寒暄，直接给出关键数字/地铁出口/价格/建议）。\n"
            f"2. 如果问题简单（天气、穿衣、短问答、闲聊），在 1~3 行内简洁收尾即可，严禁写长篇大论。\n"
            f"3. 只有在多品比价、排雷选型或分步路线规划确实需要展开时，才在第一行下方补充小节、表格或高德/电商深链。\n"
            f"4. 如需操作手机独占 App 请走 `vscreen` 并在结束前务必 `vscreen done`；严禁输出“正在启动/正在查询”等中间进度句。"
        )
        agy_cmd = ['agy', '-p', full_prompt, '--dangerously-skip-permissions', '--model', model_id]
        proc = subprocess.run(
            agy_cmd,
            cwd=str(WORKDIR),
            env=env,
            capture_output=True,
            text=True,
            timeout=1500,
        )
        out = (proc.stdout or '').strip()
        err = (proc.stderr or '').strip()
        log_path.write_text(f'MODEL={model_id}\nEFFORT={effort}\nRC={proc.returncode}\n---STDOUT---\n{out}\n---STDERR---\n{err}\n', encoding='utf-8')
        if proc.returncode != 0 or not out:
            failed = True
            if not out:
                out = f'任务执行异常（退出码 {proc.returncode}），请查看日志：\n\n```\n{err[-1500:]}\n```'
    except subprocess.TimeoutExpired:
        failed = True
        out = '任务执行超过 25 分钟已自动超时停止，已释放后台副屏。'
    except Exception as e:
        failed = True
        out = f'任务调度出错：{e}'
    finally:
        subprocess.run(['vscreen', 'done'], env=env, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        subprocess.run(['vscreen', 'release'], env=env, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        subprocess.run(['termux-notification-remove', 'neon_running'], check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        subprocess.run(['termux-wake-unlock'], check=False)

    md_file = REPORT_DIR / f'neon_{ts}.md'
    html_file = REPORT_DIR / f'neon_{ts}.html'
    md_file.write_text(f'# 任务：{prompt}\n\n> 执行模型：{model_label}（`{model_id}`）\n\n{out}\n', encoding='utf-8')
    html_file.write_text(md_to_html(f'# 任务：{prompt}\n\n{out}\n', f'氖喵[{model_label}] - {short_q}', model_label), encoding='utf-8')

    summary, receipt = extract_summary_and_receipt(out)

    write_state(
        'error' if failed else 'done',
        model_label,
        model_id,
        effort=effort,
        task='',
        started_at=0,
        pid=0,
        latest_report=str(md_file),
        latest_summary=summary,
        latest_receipt=receipt,
        unread=True,
    )

if __name__ == '__main__':
    main()
