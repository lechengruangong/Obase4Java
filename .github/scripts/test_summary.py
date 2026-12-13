#!/usr/bin/env python3
"""汇总 Surefire 测试结果并写入 GitHub Actions Job Summary,失败时列出失败用例."""
import glob
import os
import sys
import xml.etree.ElementTree as ET

REPORT_GLOB = 'Src/obase/unit-test/test/target/surefire-reports/TEST-*.xml'


def main():
    files = sorted(glob.glob(REPORT_GLOB))
    total = passed = failed = skipped = 0
    failed_cases = []

    for path in files:
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            continue
        tests = int(root.get('tests') or 0)
        failures = int(root.get('failures') or 0)
        errors = int(root.get('errors') or 0)
        skips = int(root.get('skipped') or 0)
        total += tests
        failed += failures + errors
        skipped += skips
        passed += tests - failures - errors - skips
        for case in root.findall('testcase'):
            if any(child.tag in ('failure', 'error') for child in case):
                classname = case.get('classname') or ''
                name = case.get('name') or '(unknown)'
                failed_cases.append('{0}.{1}'.format(classname, name) if classname else name)

    lines = ['## 测试结果', '']
    if not files:
        lines.append('未找到 Surefire 测试结果文件。')
    else:
        lines.extend([
            '| 运行 | 通过 | 失败 | 跳过 |',
            '|---|---|---|---|',
            '| {0} | {1} | {2} | {3} |'.format(total, passed, failed, skipped),
        ])
        if failed_cases:
            lines.extend(['', '### 失败用例', ''])
            lines.extend('- `{0}`'.format(name) for name in failed_cases[:50])
            if len(failed_cases) > 50:
                lines.append('- 其余 {0} 个失败用例省略'.format(len(failed_cases) - 50))

    text = '\n'.join(lines) + '\n'
    summary = os.environ.get('GITHUB_STEP_SUMMARY')
    if summary:
        with open(summary, 'a', encoding='utf-8') as stream:
            stream.write(text)
    sys.stdout.write(text)


if __name__ == '__main__':
    main()
