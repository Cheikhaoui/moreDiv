/**
 * Which Claude model the AI features use. The user picks one of a fixed list of options in the app header;
 * the browser sends its name in the {@value com.morediv.ai.AiModelChoice#HEADER} header and the features
 * that call Claude (advisor, statement import) read it through {@link com.morediv.ai.AiModelChoice}.
 */
package com.morediv.ai;
