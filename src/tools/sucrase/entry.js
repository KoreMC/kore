// What Kore bundles of Sucrase into src/main/resources/plugins/sucrase.js, for its plugin loader to
// strip TypeScript's types and turn imports into CommonJS. CONTRIBUTING.md says how to rebuild it.
const { transform } = require("sucrase");
globalThis.sucraseTransform = function (code, filePath, typescript) {
    return transform(code, {
        transforms: typescript ? ["typescript", "imports"] : ["imports"],
        filePath,
        disableESTransforms: true,
        production: true,
    }).code;
};
