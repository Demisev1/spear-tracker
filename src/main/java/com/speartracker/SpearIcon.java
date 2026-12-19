package com.speartracker;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Original two-tone spear, scaled for the RuneLite toolbar and panel. */
final class SpearIcon
{
	static BufferedImage draw(int size)
	{
		BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.scale(size / 32.0, size / 32.0);
		g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x743C28));
		g.drawLine(3, 29, 19, 13);
		g.setColor(new Color(0xFFCC81));
		g.setStroke(new BasicStroke(1.8f));
		g.drawLine(2, 29, 18, 13);
		g.setColor(new Color(0xFD654B));
		g.fillPolygon(new int[]{11, 14, 30, 20}, new int[]{12, 6, 2, 12}, 4);
		g.setColor(new Color(0xB72C34));
		g.fillPolygon(new int[]{11, 30, 26, 20}, new int[]{21, 2, 18, 21}, 4);
		g.setColor(new Color(0xFF9880));
		g.fillPolygon(new int[]{11, 14, 30}, new int[]{12, 6, 2}, 3);
		g.setColor(new Color(0xFFDF9F));
		g.setStroke(new BasicStroke(2.8f));
		g.drawLine(10, 16, 16, 22);
		g.drawLine(2, 27, 5, 30);
		g.dispose();
		return image;
	}
}
