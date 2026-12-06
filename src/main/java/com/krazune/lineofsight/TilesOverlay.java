/*
 * BSD 2-Clause License
 *
 * Copyright (c) 2021, Miguel Sousa
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.krazune.lineofsight;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Stroke;
import javax.inject.Inject;

import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

// One day I will refactor this mess but today is not that day
public class TilesOverlay extends Overlay
{
	Client client;

	LineOfSightPluginConfig config;

	private volatile WorldPoint[][] sightPoints = new WorldPoint[0][0];

	@Inject
	public TilesOverlay(Client client, LineOfSightPluginConfig config)
	{
		this.client = client;
		this.config = config;

		setOverlayConfigurations();
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		WorldPoint[][] currentSightPoints = sightPoints;

		if (currentSightPoints.length == 0)
		{
			return null;
		}

		if (config.outlineOnly())
		{
			renderOutlineWorldPoints(graphics, currentSightPoints);
		}
		else
		{
			renderWorldPointsFullGrid(graphics, currentSightPoints);
		}

		return null;
	}

	void updateSightTiles()
	{
		sightPoints = getSightWorldPoints();
	}

	private void setOverlayConfigurations()
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	private WorldPoint[][] getSightWorldPoints()
	{
		boolean includePlayerTile = config.includePlayerTile();
		boolean includeAsymmetrical = config.includeAsymmetrical();

		int areaLength = config.overlayRange() * 2 + 1;
		WorldPoint[][] worldPoints = new WorldPoint[areaLength][areaLength];

		Player player = client.getLocalPlayer();

		if (player == null)
		{
			return worldPoints;
		}

		WorldArea area = player.getWorldArea();

		if (area == null)
		{
			return worldPoints;
		}

		int initialX = area.getX() - config.overlayRange();
		int initialY = area.getY() - config.overlayRange();
		int maxX = area.getX() + config.overlayRange();
		int maxY = area.getY() + config.overlayRange();
		WorldView worldView = client.getTopLevelWorldView();
		int[][] collisionFlags = getCollisionFlags(worldView, area.getPlane(), includeAsymmetrical);

		for (int x = initialX, i = 0; x <= maxX; ++x, ++i)
		{
			for (int y = initialY, j = 0; y <= maxY; ++y, ++j)
			{
				WorldPoint worldPoint = new WorldPoint(x, y, area.getPlane());

				if (area.hasLineOfSightTo(worldView, worldPoint) || (x == area.getX() && y == area.getY() && includePlayerTile))
				{
					worldPoints[i][j] = worldPoint;
					continue;
				}

				if (includeAsymmetrical && hasAsymmetricalLineOfSight(area, worldPoint, worldView, collisionFlags))
				{
					worldPoints[i][j] = worldPoint;
				}
			}
		}

		return worldPoints;
	}

	private int[][] getCollisionFlags(WorldView worldView, int plane, boolean includeAsymmetrical)
	{
		if (!includeAsymmetrical)
		{
			return null;
		}

		CollisionData[] collisionMaps = worldView.getCollisionMaps();

		if (collisionMaps == null || collisionMaps[plane] == null)
		{
			return null;
		}

		return collisionMaps[plane].getFlags();
	}

	private boolean hasAsymmetricalLineOfSight(WorldArea area, WorldPoint worldPoint, WorldView worldView, int[][] collisionFlags)
	{
		if (collisionFlags == null || (worldPoint.getX() == area.getX() && worldPoint.getY() == area.getY()))
		{
			return false;
		}

		if (!worldPoint.toWorldArea().hasLineOfSightTo(worldView, area.toWorldPoint()))
		{
			return false;
		}

		LocalPoint localPoint = LocalPoint.fromWorld(worldView, worldPoint);

		if (localPoint == null)
		{
			return false;
		}

		int collisionFlag = collisionFlags[localPoint.getSceneX()][localPoint.getSceneY()];

		return (collisionFlag & CollisionDataFlag.BLOCK_LINE_OF_SIGHT_FULL) == 0;
	}

	private void renderOutlineWorldPoints(Graphics2D graphics, WorldPoint[][] sightPoints)
	{
		int areaLength = sightPoints.length;
		boolean showFill = config.showFill();
		Color fillColor = config.fillColor();
		Color borderColor = config.borderColor();
		WorldView worldView = client.getTopLevelWorldView();

		graphics.setColor(borderColor);
		graphics.setStroke(new BasicStroke(config.borderWidth()));

		for (int x = 0; x < areaLength; ++x)
		{
			for (int y = 0; y < areaLength; ++y)
			{
				WorldPoint worldPoint = sightPoints[x][y];

				if (worldPoint == null)
				{
					continue;
				}

				boolean topBorder = y == areaLength - 1 || sightPoints[x][y + 1] == null;
				boolean rightBorder = x == areaLength - 1 || sightPoints[x + 1][y] == null;
				boolean bottomBorder = y == 0 || sightPoints[x][y - 1] == null;
				boolean leftBorder = x == 0 || sightPoints[x - 1][y] == null;
				boolean hasBorder = topBorder || rightBorder || bottomBorder || leftBorder;

				// Tiles without a border only matter when they need to be filled
				if (!hasBorder && !showFill)
				{
					continue;
				}

				LocalPoint localPoint = LocalPoint.fromWorld(worldView, worldPoint);

				if (localPoint == null)
				{
					continue;
				}

				if (showFill)
				{
					Polygon tilePolygon = Perspective.getCanvasTilePoly(client, localPoint);

					if (tilePolygon != null)
					{
						graphics.setColor(fillColor);
						graphics.fill(tilePolygon);
						graphics.setColor(borderColor);
					}
				}

				if (hasBorder)
				{
					renderWorldPointBorders(graphics, localPoint, worldPoint.getPlane(), topBorder, rightBorder, bottomBorder, leftBorder);
				}
			}
		}
	}

	private void renderWorldPointBorders(Graphics2D graphics, LocalPoint localPoint, int plane, boolean topBorder, boolean rightBorder, boolean bottomBorder, boolean leftBorder)
	{
		// Each corner may be shared by two borders, so it is only projected once
		Point bottomLeft = bottomBorder || leftBorder
			? Perspective.localToCanvas(client, localPoint.plus(-64, -64), plane)
			: null;
		Point bottomRight = bottomBorder || rightBorder
			? Perspective.localToCanvas(client, localPoint.plus(64, -64), plane)
			: null;
		Point topRight = topBorder || rightBorder
			? Perspective.localToCanvas(client, localPoint.plus(64, 64), plane)
			: null;
		Point topLeft = topBorder || leftBorder
			? Perspective.localToCanvas(client, localPoint.plus(-64, 64), plane)
			: null;

		if (topBorder)
		{
			drawBorderLine(graphics, topLeft, topRight);
		}

		if (rightBorder)
		{
			drawBorderLine(graphics, bottomRight, topRight);
		}

		if (bottomBorder)
		{
			drawBorderLine(graphics, bottomLeft, bottomRight);
		}

		if (leftBorder)
		{
			drawBorderLine(graphics, bottomLeft, topLeft);
		}
	}

	private void drawBorderLine(Graphics2D graphics, Point pointA, Point pointB)
	{
		if (pointA != null && pointB != null)
		{
			graphics.drawLine(pointA.getX(), pointA.getY(), pointB.getX(), pointB.getY());
		}
	}

	private void renderWorldPointsFullGrid(Graphics2D graphics, WorldPoint[][] sightPoints)
	{
		int areaLength = sightPoints.length;
		boolean showFill = config.showFill();
		Color fillColor = config.fillColor();
		Color borderColor = config.borderColor();
		Color transparent = new Color(0, 0, 0, 0);
		Stroke stroke = new BasicStroke(config.borderWidth());
		WorldView worldView = client.getTopLevelWorldView();

		// This render pass removes interior tiles from the grid, so work on a copy
		// to keep the cached grid intact for the next frame
		WorldPoint[][] renderPoints = sightPoints;

		if (!showFill)
		{
			renderPoints = new WorldPoint[areaLength][];

			for (int i = 0; i < areaLength; ++i)
			{
				renderPoints[i] = sightPoints[i].clone();
			}
		}

		for (int x = 0; x < areaLength; ++x)
		{
			for (int y = 0; y < areaLength; ++y)
			{
				WorldPoint worldPoint = renderPoints[x][y];

				if (worldPoint == null)
				{
					continue;
				}

				LocalPoint localPoint = LocalPoint.fromWorld(worldView, worldPoint);

				if (localPoint == null)
				{
					continue;
				}

				if (!showFill)
				{
					boolean isBorder = x == 0 || x == areaLength - 1 || y == 0 || y == areaLength - 1
						|| renderPoints[x + 1][y] == null || renderPoints[x - 1][y] == null
						|| renderPoints[x][y + 1] == null || renderPoints[x][y - 1] == null;

					// Interior tiles are only rendered when filling
					if (!isBorder)
					{
						renderPoints[x][y] = null;
						continue;
					}
				}

				Polygon polygon = Perspective.getCanvasTilePoly(client, localPoint);

				if (polygon == null)
				{
					continue;
				}

				OverlayUtil.renderPolygon(graphics, polygon, borderColor, showFill ? fillColor : transparent, stroke);
			}
		}
	}
}
