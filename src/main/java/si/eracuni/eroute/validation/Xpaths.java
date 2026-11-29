package si.eracuni.eroute.validation;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Namespace-agnostic XPath helpers (local-name() based) for pulling envelope data out of invoices. */
final class Xpaths {
  private Xpaths() {}

  private static XPath xp() {
    return XPathFactory.newInstance().newXPath();
  }

  static String text(Node ctx, String expr) {
    try {
      String s = (String) xp().evaluate(expr, ctx, XPathConstants.STRING);
      s = s == null ? null : s.trim();
      return s == null || s.isEmpty() ? null : s;
    } catch (Exception e) {
      throw new IllegalArgumentException("Bad XPath " + expr, e);
    }
  }

  static NodeList nodes(Node ctx, String expr) {
    try {
      return (NodeList) xp().evaluate(expr, ctx, XPathConstants.NODESET);
    } catch (Exception e) {
      throw new IllegalArgumentException("Bad XPath " + expr, e);
    }
  }

  /** Splits on '/' outside of [...] predicates; a leading '/' yields an empty first step. */
  private static java.util.List<String> splitSteps(String path) {
    java.util.List<String> out = new java.util.ArrayList<>();
    int depth = 0;
    StringBuilder cur = new StringBuilder();
    for (char c : path.toCharArray()) {
      if (c == '[') {
        depth++;
      } else if (c == ']') {
        depth--;
      }
      if (c == '/' && depth == 0) {
        out.add(cur.toString());
        cur.setLength(0);
      } else {
        cur.append(c);
      }
    }
    out.add(cur.toString());
    return out;
  }

  /** Builds a path like /*[local-name()='a']/*[local-name()='b'] from "a/b". */
  static String p(String path) {
    StringBuilder sb = new StringBuilder();
    for (String step : splitSteps(path)) {
      if (step.isEmpty()) {
        sb.append('/');
        continue;
      }
      if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '/') {
        sb.append('/');
      }
      if (step.startsWith("@")) {
        sb.append(step);
      } else {
        String pred = "";
        int b = step.indexOf('[');
        if (b > 0) {
          pred = step.substring(b);
          step = step.substring(0, b);
        }
        sb.append("*[local-name()='").append(step).append("']").append(pred);
      }
    }
    return sb.toString();
  }
}
