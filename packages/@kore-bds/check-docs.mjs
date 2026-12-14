// Checks that everything the @kore-bds typings declare has a description, as editors show them on hover: every
// export, and every member of an exported class, interface or enum, has a /** */ comment just before it. A member
// written over several lines counts once, by its first, and a setter goes by its getter's comment.
//
//     node packages/@kore-bds/check-docs.mjs [file.d.ts ...]
//
// With no files, it checks core's, admin's and ui's typings. Each one missing a description is listed, and it fails.
import { readFileSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const files = process.argv.length > 2 ? process.argv.slice(2) : ['core/index.d.ts', 'admin/index.d.ts', 'ui/index.d.ts'].map((file) => join(here, file));

/** [line] without strings, template literals and line comments, so their brackets don't count. */
function code(line) {
    return line
        .replace(/'(?:\\.|[^'\\])*'|"(?:\\.|[^"\\])*"|`(?:\\.|[^`\\])*`/g, '""')
        .replace(/\/\/.*$/, '');
}

/** Whether the line before [index], past blank lines and `// @ts-...` ones, ends a /** *\/ comment. */
function described(lines, index) {
    let before = index - 1;
    while (before >= 0 && (lines[before].trim() === '' || /^\s*\/\/\s*@ts-/.test(lines[before]))) before--;
    return before >= 0 && lines[before].trim().endsWith('*/') && isDoc(lines, before);
}

/** Whether the comment ending on line [end] opens with /**, not /*. */
function isDoc(lines, end) {
    for (let line = end; line >= 0; line--) {
        const start = lines[line].indexOf('/*');
        if (start >= 0) return lines[line].startsWith('/**', start);
    }
    return false;
}

let missing = 0;
for (const file of files) {
    const lines = readFileSync(file, 'utf8').split(/\r?\n/);
    let braces = 0; // { } deep: 0 at the top, 1 in a class, interface or enum's body
    let open = 0; // ( [ deep, within a declaration written over several lines
    let inComment = false;
    let lastGetter = null;
    let declaration = ''; // the top-level declaration being read
    let inBody = false; // whether { } 1 deep is a class, interface or enum's body, not a type's { [K in ...]: ... }
    const problems = [];

    lines.forEach((line, index) => {
        const text = line.trim();
        if (inComment) {
            if (text.includes('*/')) inComment = false;
            return;
        }
        if (text.startsWith('/*')) {
            if (!text.includes('*/')) inComment = true;
            return;
        }

        const starts = open === 0 && text !== '' && !text.startsWith('//') && !text.startsWith('}');
        if (starts && braces === 0) declaration = text;
        if (starts && braces === 0 && /^export\s/.test(text) && !/^export\s*\{/.test(text)) {
            if (!described(lines, index)) problems.push(index);
        } else if (starts && braces === 1 && inBody && !/^private constructor\b/.test(text)) {
            const setter = text.match(/^(?:static\s+)?set\s+([\w$]+)\s*\(/);
            if (setter && setter[1] === lastGetter) {
                // A setter is described by its getter.
            } else if (!described(lines, index)) {
                problems.push(index);
            }
            lastGetter = text.match(/^(?:static\s+)?get\s+([\w$]+)\s*\(/)?.[1] ?? null;
        }

        for (const char of code(line)) {
            if (char === '{' && braces++ === 0) inBody = /^(?:export\s+)?(?:declare\s+)?(?:abstract\s+)?(?:class|interface|enum)\b/.test(declaration);
            else if (char === '}') braces--;
            else if (char === '(' || char === '[') open++;
            else if (char === ')' || char === ']') open--;
        }
    });

    const name = relative(process.cwd(), file);
    for (const index of problems) console.log(`${name}:${index + 1}: no description for ${lines[index].trim().slice(0, 80)}`);
    if (!problems.length) console.log(`${name}: everything is described`);
    missing += problems.length;
}

if (missing) {
    console.log(`\n${missing} without a description: give each a /** */ comment, with @remarks, as the rest have`);
    process.exit(1);
}
