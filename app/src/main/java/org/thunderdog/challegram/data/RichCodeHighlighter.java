/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package org.thunderdog.challegram.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.N;
import org.thunderdog.challegram.util.text.CodeHighlighter;
import org.thunderdog.challegram.util.text.CodeLanguageDetector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RichCodeHighlighter {
  private static final int FIELDS_PER_TOKEN = 3;

  static final class Token {
    final int start;
    final int end;
    final int colorId;

    Token (int start, int end, int colorId) {
      this.start = start;
      this.end = end;
      this.colorId = colorId;
    }
  }

  private RichCodeHighlighter () { }

  @NonNull
  static List<Token> highlight (@Nullable String language, @NonNull String code) {
    if (code.isEmpty()) {
      return Collections.emptyList();
    }
    final String trimmedLanguage = language != null ? language.trim() : "";
    final String foundLanguage = trimmedLanguage.isEmpty() ? CodeLanguageDetector.detect(code) : trimmedLanguage;
    final int[] ranges = foundLanguage != null ? N.highlightCode(code, foundLanguage) : null;
    if (ranges == null) {
      return Collections.emptyList();
    }
    final List<Token> tokens = new ArrayList<>(ranges.length / FIELDS_PER_TOKEN);
    for (int i = 0; i + FIELDS_PER_TOKEN <= ranges.length; i += FIELDS_PER_TOKEN) {
      final int colorId = CodeHighlighter.COLOR_IDS[ranges[i + 2] & CodeHighlighter.STYLE_COLOR_MASK];
      if (colorId != 0) {
        tokens.add(new Token(ranges[i], ranges[i + 1], colorId));
      }
    }
    return tokens;
  }
}
